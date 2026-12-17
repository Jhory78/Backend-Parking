package com.parking.infrastructure.adapter.in.rest.mapper;

import com.parking.application.port.in.RegisterPaymentCommand;
import com.parking.application.port.in.VoidPaymentCommand;
import com.parking.domain.entity.Charge;
import com.parking.domain.entity.Payment;
import com.parking.domain.entity.RateType;
import com.parking.domain.entity.StayBilling;
import com.parking.domain.entity.Tariff;
import com.parking.domain.entity.TariffOverview;
import com.parking.domain.entity.TariffSettings;
import com.parking.domain.entity.User;
import com.parking.domain.entity.VehicleEntry;
import com.parking.domain.entity.VehicleType;
import com.parking.infrastructure.adapter.in.rest.dto.EntryResponse;
import com.parking.infrastructure.adapter.in.rest.dto.PaymentResponse;
import com.parking.infrastructure.adapter.in.rest.dto.ReasonRequest;
import com.parking.infrastructure.adapter.in.rest.dto.ReceiptResponse;
import com.parking.infrastructure.adapter.in.rest.dto.RegisterPaymentRequest;
import com.parking.infrastructure.adapter.in.rest.dto.TariffResponse;
import org.springframework.stereotype.Component;

import java.time.format.DateTimeFormatter;
import java.util.Arrays;

/**
 * Rates (RF-27), payments (RF-30, RF-32) and receipts (RF-31).
 */
@Component
public class BillingRestMapper {

    private static final DateTimeFormatter HOURS_AND_MINUTES = DateTimeFormatter.ofPattern("HH:mm");

    public TariffResponse toResponse(TariffOverview overview) {
        Tariff tariff = overview.tariff();
        TariffSettings settings = tariff.settings();
        return new TariffResponse(
                Arrays.stream(VehicleType.values())
                        .map(vehicleType -> new TariffResponse.VehicleRates(vehicleType,
                                tariff.hourlyRate(vehicleType, RateType.STANDARD),
                                tariff.hourlyRate(vehicleType, RateType.NIGHT),
                                tariff.hourlyRate(vehicleType, RateType.HOLIDAY)))
                        .toList(),
                HOURS_AND_MINUTES.format(settings.getNightStart()),
                HOURS_AND_MINUTES.format(settings.getNightEnd()),
                settings.getMinimumCharge(),
                settings.getTimeZone(),
                overview.applicableNow(),
                overview.upcomingHolidays().stream()
                        .map(holiday -> new TariffResponse.HolidayResponse(holiday.getDate(), holiday.getName()))
                        .toList());
    }

    public RegisterPaymentCommand toCommand(RegisterPaymentRequest request, Long operatorId) {
        return new RegisterPaymentCommand(request.entryId(), request.method(), operatorId);
    }

    public VoidPaymentCommand toCommand(Long paymentId, ReasonRequest request, Long adminId) {
        return new VoidPaymentCommand(paymentId, request.reason(), adminId);
    }

    public PaymentResponse toResponse(Payment payment) {
        return new PaymentResponse(
                payment.getId(),
                payment.getEntry().getId(),
                payment.getPlate(),
                payment.getKind(),
                payment.getChargedFrom(),
                payment.getChargedUntil(),
                payment.getAmount(),
                payment.getMethod(),
                payment.getPaidAt(),
                payment.isVoided() || !payment.getEntry().isActive()
                        ? null
                        : payment.getPaidAt().plus(StayBilling.EXIT_GRACE),
                toOperator(payment.getRegisteredBy()),
                payment.isVoided(),
                payment.getVoidedAt(),
                toOperator(payment.getVoidedBy()),
                payment.getVoidReason());
    }

    /** RF-31: the charge comes from the payment, which can be the stay or extra time (RF-56). */
    public ReceiptResponse toReceipt(Payment payment) {
        VehicleEntry entry = payment.getEntry();
        Charge charge = payment.getCharge();
        return new ReceiptResponse(
                "RC-%06d".formatted(payment.getId()),
                payment.getId(),
                entry.getId(),
                payment.getPlate(),
                entry.getVehicleType(),
                entry.getSpace().getCode(),
                entry.getEntryTime(),
                entry.getExitTime(),
                entry.durationMinutes(),
                payment.getKind(),
                payment.getChargedFrom(),
                payment.getChargedUntil(),
                new EntryResponse.ChargeSummary(charge.rateType(), charge.hourlyRate(), charge.billedHours(),
                        charge.minimumApplied(), payment.getAmount()),
                payment.getMethod(),
                payment.getPaidAt(),
                toOperator(payment.getRegisteredBy()),
                payment.isVoided(),
                payment.getVoidedAt(),
                payment.getVoidReason());
    }

    private static EntryResponse.Operator toOperator(User user) {
        return user == null ? null : new EntryResponse.Operator(user.getId(), user.getName());
    }
}
