package com.parking.infrastructure.adapter.in.rest.mapper;

import com.parking.application.port.in.RegisterEntryCommand;
import com.parking.domain.entity.AmountDue;
import com.parking.domain.entity.Charge;
import com.parking.domain.entity.EntryHistoryPage;
import com.parking.domain.entity.ParkingSpace;
import com.parking.domain.entity.Payment;
import com.parking.domain.entity.PaymentStatus;
import com.parking.domain.entity.PlateRecognition;
import com.parking.domain.entity.StayBilling;
import com.parking.domain.entity.User;
import com.parking.domain.entity.VehicleEntry;
import com.parking.domain.entity.VehicleStatus;
import com.parking.infrastructure.adapter.in.rest.dto.AmountDueResponse;
import com.parking.infrastructure.adapter.in.rest.dto.EntryHistoryResponse;
import com.parking.infrastructure.adapter.in.rest.dto.EntryResponse;
import com.parking.infrastructure.adapter.in.rest.dto.PlateRecognitionResponse;
import com.parking.infrastructure.adapter.in.rest.dto.RegisterEntryRequest;
import com.parking.infrastructure.adapter.in.rest.dto.VehicleStatusResponse;
import com.parking.infrastructure.config.OcrProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
public class EntryRestMapper {

    private final OcrProperties ocrProperties;

    public RegisterEntryCommand toCommand(RegisterEntryRequest request, Long operatorId) {
        return new RegisterEntryCommand(request.plate(), request.vehicleType(), operatorId);
    }

    /**
     * For an entry whose payments are not loaded: one just registered or still inside without paying.
     * Its payment status follows from its charge alone.
     */
    public EntryResponse toResponse(VehicleEntry entry) {
        return toResponse(entry, List.of());
    }

    /**
     * @param validPayments the payments of {@code entry} that were not voided; empty when it was not paid.
     */
    public EntryResponse toResponse(VehicleEntry entry, List<Payment> validPayments) {
        ParkingSpace space = entry.getSpace();
        Payment payment = StayBilling.lastPayment(validPayments).orElse(null);
        return new EntryResponse(
                entry.getId(),
                entry.getPlate(),
                entry.getVehicleType(),
                new EntryResponse.AssignedSpace(space.getId(), space.getCode()),
                entry.getEntryTime(),
                entry.getExitTime(),
                entry.durationMinutes(),
                entry.getStatus(),
                toOperator(entry.getRegisteredBy()),
                toSummary(entry.getCharge()),
                PaymentStatus.of(entry, payment),
                toSummary(payment),
                validPayments.isEmpty() ? null : validPayments.stream().mapToLong(Payment::getAmount).sum());
    }

    static EntryResponse.ChargeSummary toSummary(Charge charge) {
        if (charge == null) {
            return null;
        }
        return new EntryResponse.ChargeSummary(charge.rateType(), charge.hourlyRate(), charge.billedHours(),
                charge.minimumApplied(), charge.amount());
    }

    private static EntryResponse.PaymentSummary toSummary(Payment payment) {
        if (payment == null) {
            return null;
        }
        return new EntryResponse.PaymentSummary(payment.getId(), payment.getKind(), payment.getAmount(),
                payment.getMethod(), payment.getPaidAt(), toOperator(payment.getRegisteredBy()));
    }

    private static EntryResponse.Operator toOperator(User operator) {
        return operator == null ? null : new EntryResponse.Operator(operator.getId(), operator.getName());
    }

    public List<EntryResponse> toResponses(List<VehicleEntry> entries) {
        return entries.stream().map(this::toResponse).toList();
    }

    public EntryHistoryResponse toResponse(EntryHistoryPage history) {
        List<EntryResponse> content = history.entries().stream()
                .map(entry -> toResponse(entry, history.paymentsOf(entry)))
                .toList();
        return new EntryHistoryResponse(content, history.page(), history.size(),
                history.totalElements(), history.totalPages());
    }

    public VehicleStatusResponse toResponse(VehicleStatus status) {
        VehicleEntry entry = status.entry();
        return new VehicleStatusResponse(entry.getPlate(), status.state(), status.checkedAt(), status.minutesInside(),
                toResponse(status.amountDue()), status.amountPaid(), status.exitDeadline(),
                toResponse(entry, status.validPayments()));
    }

    private static AmountDueResponse toResponse(AmountDue amountDue) {
        if (amountDue == null) {
            return null;
        }
        return new AmountDueResponse(amountDue.kind(), amountDue.chargedFrom(), amountDue.chargedUntil(),
                toSummary(amountDue.charge()));
    }

    public PlateRecognitionResponse toResponse(PlateRecognition recognition) {
        return new PlateRecognitionResponse(
                recognition.plate(),
                recognition.confidence(),
                recognition.confidence() < ocrProperties.confidenceThreshold(),
                recognition.vehicleType(),
                recognition.validFormat(),
                recognition.alreadyInside());
    }
}
