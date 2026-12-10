package com.parking.infrastructure.adapter.in.rest.dto;

import com.parking.domain.entity.RateType;
import com.parking.domain.entity.VehicleType;

import java.time.LocalDate;
import java.util.List;

/**
 * RF-27: the tariff in force. Amounts in whole Colombian pesos.
 *
 * @param nightStart       {@code "HH:mm"}, local time of {@code timeZone}.
 * @param nightEnd         {@code "HH:mm"}, exclusive; before {@code nightStart} when the range crosses midnight.
 * @param applicableNow    rate a vehicle leaving now would pay.
 * @param upcomingHolidays from today on.
 */
public record TariffResponse(
        List<VehicleRates> rates,
        String nightStart,
        String nightEnd,
        long minimumCharge,
        String timeZone,
        RateType applicableNow,
        List<HolidayResponse> upcomingHolidays
) {

    /** Hourly rates of one vehicle type. */
    public record VehicleRates(VehicleType vehicleType, long standard, long night, long holiday) {
    }

    public record HolidayResponse(LocalDate date, String name) {
    }
}
