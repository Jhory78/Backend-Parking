package com.parking.infrastructure.adapter.in.rest.mapper;

import com.parking.application.port.in.RegisterPaymentCommand;
import com.parking.domain.entity.Payment;
import com.parking.domain.entity.RateType;
import com.parking.domain.entity.Tariff;
import com.parking.domain.entity.TariffOverview;
import com.parking.domain.entity.TariffSettings;
import com.parking.domain.entity.User;
import com.parking.domain.entity.VehicleType;
import com.parking.infrastructure.adapter.in.rest.dto.EntryResponse;
import com.parking.infrastructure.adapter.in.rest.dto.PaymentResponse;
import com.parking.infrastructure.adapter.in.rest.dto.RegisterPaymentRequest;
import com.parking.infrastructure.adapter.in.rest.dto.TariffResponse;
import org.springframework.stereotype.Component;

import java.time.format.DateTimeFormatter;
import java.util.Arrays;

/**
 * Rates (RF-27) and payments (RF-30).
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

    public PaymentResponse toResponse(Payment payment) {
        User operator = payment.getRegisteredBy();
        return new PaymentResponse(
                payment.getId(),
                payment.getEntry().getId(),
                payment.getPlate(),
                payment.getAmount(),
                payment.getMethod(),
                payment.getPaidAt(),
                new EntryResponse.Operator(operator.getId(), operator.getName()));
    }
}
