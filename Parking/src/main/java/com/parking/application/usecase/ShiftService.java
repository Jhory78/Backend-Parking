package com.parking.application.usecase;

import com.parking.application.port.in.CloseShiftCommand;
import com.parking.application.port.in.CloseShiftUseCase;
import com.parking.application.port.in.FindShiftClosuresUseCase;
import com.parking.application.port.in.RecordAuditEventUseCase;
import com.parking.application.port.out.PaymentRepositoryPort;
import com.parking.application.port.out.ShiftClosureRepositoryPort;
import com.parking.application.port.out.TariffRepositoryPort;
import com.parking.application.port.out.UserRepositoryPort;
import com.parking.application.port.out.VehicleEntryRepositoryPort;
import com.parking.domain.entity.AuditAction;
import com.parking.domain.entity.AuditActor;
import com.parking.domain.entity.AuditEntityType;
import com.parking.domain.entity.AuditEvent;
import com.parking.domain.entity.Role;
import com.parking.domain.entity.ShiftClosure;
import com.parking.domain.entity.User;
import com.parking.domain.exception.EmptyShiftException;
import com.parking.domain.exception.FieldValidationException;
import com.parking.domain.exception.ShiftClosureNotFoundException;
import com.parking.domain.exception.UserNotFoundException;
import com.parking.domain.shift.ShiftClosureDetail;
import com.parking.domain.shift.ShiftClosurePage;
import com.parking.domain.shift.ShiftSummary;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;

@Service
@RequiredArgsConstructor
public class ShiftService implements CloseShiftUseCase, FindShiftClosuresUseCase {

    private final ShiftClosureRepositoryPort closureRepository;
    private final VehicleEntryRepositoryPort entryRepository;
    private final PaymentRepositoryPort paymentRepository;
    private final UserRepositoryPort userRepository;
    private final TariffRepositoryPort tariffRepository;
    private final RecordAuditEventUseCase auditLog;
    private final Clock clock;

    @Override
    @Transactional(readOnly = true)
    public ShiftSummary currentShift(Long operatorId) {
        User operator = user(operatorId);
        return summary(operator, previousClosing(operator), clock.instant());
    }

    @Override
    @Transactional
    public ShiftClosureDetail closeShift(CloseShiftCommand command) {
        User operator = user(command.operatorId());
        ShiftSummary summary = summary(operator, previousClosing(operator), clock.instant());
        if (summary.isEmpty()) {
            throw new EmptyShiftException();
        }
        ShiftClosure closure = closureRepository.save(
                ShiftClosure.close(operator, summary, command.cashCounted(), command.notes()));

        auditLog.record(AuditEvent.of(AuditAction.SHIFT_CLOSED, AuditEntityType.SHIFT_CLOSURE, closure.getId())
                .after(AuditEvent.values("startedAt", closure.getStartedAt(), "closedAt", closure.getClosedAt(),
                        "entries", closure.getEntries(), "exits", closure.getExits(),
                        "payments", closure.getPayments(), "totalAmount", closure.getTotalAmount(),
                        "cashAmount", closure.getCashAmount(), "cashCounted", closure.getCashCounted()))
                .by(AuditActor.of(operator)));
        return new ShiftClosureDetail(closure, summary, timeZone());
    }

    @Override
    @Transactional(readOnly = true)
    public ShiftClosurePage findClosures(Long requesterId, Long operatorId, int page, int size) {
        if (page < 0) {
            throw new FieldValidationException("page", "La página no puede ser negativa");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new FieldValidationException("size",
                    "El tamaño de página debe estar entre 1 y %d".formatted(MAX_PAGE_SIZE));
        }
        User requester = user(requesterId);
        Long filter = requester.getRole() == Role.ADMIN ? operatorId : requester.getId();
        return closureRepository.findPage(filter, page, size);
    }

    @Override
    @Transactional(readOnly = true)
    public ShiftClosureDetail findClosure(Long requesterId, Long closureId) {
        User requester = user(requesterId);
        ShiftClosure closure = closureRepository.findById(closureId)
                .filter(found -> requester.getRole() == Role.ADMIN
                        || found.getOperator().getId().equals(requester.getId()))
                .orElseThrow(ShiftClosureNotFoundException::new);
        Instant previousClosing = closureRepository.findPrevious(closure).map(ShiftClosure::getClosedAt).orElse(null);
        ShiftSummary summary = summary(closure.getOperator(), previousClosing, closure.getClosedAt());
        return new ShiftClosureDetail(closure, summary, timeZone());
    }

    /** End of the previous closing of the operator; null when it never closed a shift. */
    private Instant previousClosing(User operator) {
        return closureRepository.findLatestByOperator(operator.getId()).map(ShiftClosure::getClosedAt).orElse(null);
    }

    /**
     * A shift takes the movements after the previous closing and up to its own closing, both instants seen the
     * same way by every shift: a movement made at the very instant of a closing belongs to the shift closed then.
     *
     * @param previousClosing null for the first shift of the operator: it starts at its first movement.
     */
    private ShiftSummary summary(User operator, Instant previousClosing, Instant end) {
        Instant after = previousClosing == null ? Instant.EPOCH : previousClosing;
        return ShiftSummary.of(operator, previousClosing, end,
                entryRepository.findRegisteredBy(operator.getId(), after, end),
                entryRepository.findExitsRegisteredBy(operator.getId(), after, end),
                paymentRepository.findRegisteredBy(operator.getId(), after, end));
    }

    private User user(Long userId) {
        return userRepository.findById(userId).orElseThrow(UserNotFoundException::new);
    }

    private String timeZone() {
        return tariffRepository.load().settings().zone().getId();
    }
}
