package com.parking.application.usecase;

import com.parking.application.port.in.CancelEntryCommand;
import com.parking.application.port.in.CancelEntryUseCase;
import com.parking.application.port.in.FindEntriesUseCase;
import com.parking.application.port.in.RecognizePlateUseCase;
import com.parking.application.port.in.RecordAuditEventUseCase;
import com.parking.application.port.in.RegisterEntryCommand;
import com.parking.application.port.in.RegisterEntryUseCase;
import com.parking.application.port.in.RegisterExitUseCase;
import com.parking.application.port.in.SpaceAllocationUseCase;
import com.parking.application.port.out.ExitBarrierPort;
import com.parking.application.port.out.PaymentRepositoryPort;
import com.parking.application.port.out.PlateRecognitionPort;
import com.parking.application.port.out.TariffRepositoryPort;
import com.parking.application.port.out.UserRepositoryPort;
import com.parking.application.port.out.VehicleEntryRepositoryPort;
import com.parking.domain.entity.AmountDue;
import com.parking.domain.entity.AuditAction;
import com.parking.domain.entity.AuditActor;
import com.parking.domain.entity.AuditEntityType;
import com.parking.domain.entity.AuditEvent;
import com.parking.domain.entity.EntryHistoryPage;
import com.parking.domain.entity.EntryHistoryQuery;
import com.parking.domain.entity.EntryStatus;
import com.parking.domain.entity.LicensePlate;
import com.parking.domain.entity.ParkingSpace;
import com.parking.domain.entity.Payment;
import com.parking.domain.entity.PlateReading;
import com.parking.domain.entity.PlateRecognition;
import com.parking.domain.entity.Role;
import com.parking.domain.entity.StayBilling;
import com.parking.domain.entity.Tariff;
import com.parking.domain.entity.User;
import com.parking.domain.entity.VehicleEntry;
import com.parking.domain.entity.VehicleStatus;
import com.parking.domain.entity.VehicleType;
import com.parking.domain.exception.ActiveEntryNotFoundException;
import com.parking.domain.exception.EntryCancellationExpiredException;
import com.parking.domain.exception.EntryHasPaymentsException;
import com.parking.domain.exception.EntryNotFoundException;
import com.parking.domain.exception.FieldValidationException;
import com.parking.domain.exception.PaymentRequiredException;
import com.parking.domain.exception.PlateNotRecognizedException;
import com.parking.domain.exception.UserNotFoundException;
import com.parking.domain.exception.VehicleAlreadyInsideException;
import com.parking.domain.exception.VehicleNotRegisteredException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

/**
 * Vehicle entries and exits by plate (RF-01..11).
 * <p>
 * The OCR only proposes the plate; the entry is registered when the operator
 * confirms it. Spaces are taken and freed through {@link SpaceAllocationUseCase}. The vehicle pays before
 * leaving (RF-56): the exit is allowed only within the grace time after the payment, and then it frees the
 * space and opens the exit barrier. A cancelled entry frees its space at once.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class EntryService implements RecognizePlateUseCase, RegisterEntryUseCase, RegisterExitUseCase,
        CancelEntryUseCase, FindEntriesUseCase {

    static final String IMAGE_FIELD = "image";
    static final int MAX_IMAGE_BYTES = 5 * 1024 * 1024;
    static final int MAX_HISTORY_PAGE_SIZE = 100;
    static final int MIN_REASON_LENGTH = 5;
    static final int MAX_REASON_LENGTH = 255;

    private static final byte[] JPEG_SIGNATURE = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};
    private static final byte[] PNG_SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};

    private final PlateRecognitionPort plateRecognition;
    private final VehicleEntryRepositoryPort entryRepository;
    private final UserRepositoryPort userRepository;
    private final SpaceAllocationUseCase spaceAllocation;
    private final TariffRepositoryPort tariffRepository;
    private final PaymentRepositoryPort paymentRepository;
    private final ExitBarrierPort exitBarrier;
    private final RecordAuditEventUseCase auditLog;
    private final Clock clock;

    @Override
    public PlateRecognition recognize(byte[] image) {
        validateImage(image);

        PlateReading reading = plateRecognition.read(image).orElseThrow(PlateNotRecognizedException::new);
        LicensePlate plate = readPlate(reading);

        return new PlateRecognition(
                plate.value(),
                reading.confidence(),
                plate.vehicleType().orElse(null),
                entryRepository.existsActiveByPlate(plate.value()));
    }

    @Override
    @Transactional
    public VehicleEntry registerEntry(RegisterEntryCommand command) {
        LicensePlate plate = LicensePlate.of(command.plate());
        VehicleType vehicleType = Optional.ofNullable(command.vehicleType())
                .or(plate::vehicleType)
                .orElseThrow(() -> new FieldValidationException("vehicleType",
                        "No se reconoce el formato de la placa; indica el tipo de vehículo"));

        if (entryRepository.existsActiveByPlate(plate.value())) {
            throw new VehicleAlreadyInsideException(plate.value());
        }

        User operator = userRepository.findById(command.operatorId()).orElseThrow(UserNotFoundException::new);

        Instant entryTime = now();
        ParkingSpace space = spaceAllocation.assignFirstAvailable(vehicleType, plate, entryTime);
        VehicleEntry entry = entryRepository.save(VehicleEntry.register(plate, vehicleType, space, entryTime, operator));

        auditLog.record(AuditEvent.of(AuditAction.VEHICLE_ENTRY_REGISTERED, AuditEntityType.VEHICLE_ENTRY, entry.getId())
                .after(AuditEvent.values("plate", entry.getPlate(), "vehicleType", entry.getVehicleType(),
                        "space", space.getCode(), "status", entry.getStatus()))
                .by(AuditActor.of(operator)));
        return entry;
    }

    @Override
    @Transactional
    public VehicleStatus registerExit(String rawPlate, Long operatorId) {
        return exit(LicensePlate.of(rawPlate), operatorId, "MANUAL");
    }

    @Override
    @Transactional
    public VehicleStatus registerExitByCamera(byte[] image, Long operatorId) {
        validateImage(image);
        PlateReading reading = plateRecognition.read(image).orElseThrow(PlateNotRecognizedException::new);
        return exit(readPlate(reading), operatorId, "CAMERA");
    }

    /** RF-56: only a vehicle that paid and is within the grace time leaves; otherwise the barrier stays closed. */
    private VehicleStatus exit(LicensePlate plate, Long operatorId, String source) {
        VehicleEntry entry = entryRepository.findActiveByPlate(plate.value())
                .orElseThrow(() -> new ActiveEntryNotFoundException(plate.value()));
        Instant exitTime = now();
        List<Payment> validPayments = paymentRepository.findValidByEntryIds(List.of(entry.getId()));
        Tariff tariff = tariffRepository.load();
        Optional<AmountDue> due = StayBilling.amountDue(entry, validPayments, tariff, exitTime);
        if (due.isPresent()) {
            throw new PaymentRequiredException(entry.getPlate(), due.get());
        }

        EntryStatus oldStatus = entry.getStatus();
        User operator = userRepository.findById(operatorId).orElseThrow(UserNotFoundException::new);
        entry.close(exitTime, operator);
        VehicleEntry closedEntry = entryRepository.save(entry);
        boolean spaceReleased = spaceAllocation.releaseHeldBy(closedEntry);
        exitBarrier.open(closedEntry.getPlate());

        auditLog.record(AuditEvent.of(AuditAction.VEHICLE_EXIT_REGISTERED, AuditEntityType.VEHICLE_ENTRY,
                        closedEntry.getId())
                .before(AuditEvent.values("plate", closedEntry.getPlate(), "space", closedEntry.getSpace().getCode(),
                        "status", oldStatus))
                .after(AuditEvent.values("plate", closedEntry.getPlate(), "space", closedEntry.getSpace().getCode(),
                        "status", closedEntry.getStatus(), "durationMinutes", closedEntry.durationMinutes(),
                        "amountPaid", validPayments.stream().mapToLong(Payment::getAmount).sum(),
                        "spaceReleased", spaceReleased, "source", source)));
        return VehicleStatus.of(closedEntry, validPayments, tariff, exitTime);
    }

    @Override
    @Transactional
    public VehicleEntry cancelEntry(CancelEntryCommand command) {
        String reason = command.reason() == null ? "" : command.reason().strip();
        if (reason.length() < MIN_REASON_LENGTH || reason.length() > MAX_REASON_LENGTH) {
            throw new FieldValidationException("reason", "El motivo debe tener entre %d y %d caracteres"
                    .formatted(MIN_REASON_LENGTH, MAX_REASON_LENGTH));
        }
        VehicleEntry entry = entryRepository.findById(command.entryId()).orElseThrow(EntryNotFoundException::new);
        User operator = userRepository.findById(command.operatorId()).orElseThrow(UserNotFoundException::new);
        Instant cancelledAt = now();
        if (entry.isActive() && operator.getRole() != Role.ADMIN
                && Duration.between(entry.getEntryTime(), cancelledAt).compareTo(OPERATOR_CANCELLATION_WINDOW) > 0) {
            throw new EntryCancellationExpiredException(OPERATOR_CANCELLATION_WINDOW.toMinutes());
        }
        if (entry.isActive() && paymentRepository.existsValidByEntryId(entry.getId())) {
            throw new EntryHasPaymentsException();
        }

        EntryStatus oldStatus = entry.getStatus();
        entry.cancel(cancelledAt);
        VehicleEntry cancelledEntry = entryRepository.save(entry);
        boolean spaceReleased = spaceAllocation.releaseHeldBy(cancelledEntry);

        auditLog.record(AuditEvent.of(AuditAction.VEHICLE_ENTRY_CANCELLED, AuditEntityType.VEHICLE_ENTRY,
                        cancelledEntry.getId())
                .before(AuditEvent.values("plate", cancelledEntry.getPlate(),
                        "space", cancelledEntry.getSpace().getCode(), "status", oldStatus))
                .after(AuditEvent.values("plate", cancelledEntry.getPlate(),
                        "space", cancelledEntry.getSpace().getCode(), "status", cancelledEntry.getStatus(),
                        "spaceReleased", spaceReleased, "reason", reason))
                .by(AuditActor.of(operator)));
        return cancelledEntry;
    }

    @Override
    public List<VehicleEntry> findActiveEntries() {
        return entryRepository.findAllActive();
    }

    @Override
    public EntryHistoryPage findHistory(EntryHistoryQuery query) {
        if (query.page() < 0) {
            throw new FieldValidationException("page", "La página no puede ser negativa");
        }
        if (query.size() < 1 || query.size() > MAX_HISTORY_PAGE_SIZE) {
            throw new FieldValidationException("size",
                    "El tamaño de página debe estar entre 1 y %d".formatted(MAX_HISTORY_PAGE_SIZE));
        }
        if (query.from() != null && query.to() != null && query.from().isAfter(query.to())) {
            throw new FieldValidationException("from", "La fecha inicial no puede ser posterior a la final");
        }

        String plate = LicensePlate.normalize(query.plate());
        EntryHistoryPage history = entryRepository.findHistory(query.withPlate(plate.isEmpty() ? null : plate));

        // Only entries with a charge can have a payment; one query for the whole page
        List<Long> chargedEntryIds = history.entries().stream()
                .filter(entry -> entry.getCharge() != null)
                .map(VehicleEntry::getId)
                .toList();
        return chargedEntryIds.isEmpty()
                ? history
                : history.withPayments(paymentRepository.findValidByEntryIds(chargedEntryIds));
    }

    @Override
    public VehicleStatus findVehicleStatus(String rawPlate) {
        LicensePlate plate = LicensePlate.of(rawPlate);
        VehicleEntry entry = entryRepository.findLatestNotCancelledByPlate(plate.value())
                .orElseThrow(() -> new VehicleNotRegisteredException(plate.value()));
        List<Payment> validPayments = paymentRepository.findValidByEntryIds(List.of(entry.getId()));
        return VehicleStatus.of(entry, validPayments, tariffRepository.load(), now());
    }

    private static LicensePlate readPlate(PlateReading reading) {
        return LicensePlate.fromOcr(reading.text()).orElseThrow(PlateNotRecognizedException::new);
    }

    /** RF-01: JPEG or PNG, checked by content (the declared content type can lie). */
    private void validateImage(byte[] image) {
        if (image == null || image.length == 0) {
            throw new FieldValidationException(IMAGE_FIELD, "La imagen es obligatoria");
        }
        if (image.length > MAX_IMAGE_BYTES) {
            throw new FieldValidationException(IMAGE_FIELD, "La imagen no puede superar 5 MB");
        }
        if (!startsWith(image, JPEG_SIGNATURE) && !startsWith(image, PNG_SIGNATURE)) {
            throw new FieldValidationException(IMAGE_FIELD, "La imagen debe ser JPEG o PNG");
        }
    }

    private static boolean startsWith(byte[] content, byte[] signature) {
        if (content.length < signature.length) {
            return false;
        }
        for (int i = 0; i < signature.length; i++) {
            if (content[i] != signature[i]) {
                return false;
            }
        }
        return true;
    }

    /** Whole seconds: the API returns times like {@code 2026-10-14T15:30:00Z}. */
    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.SECONDS);
    }
}
