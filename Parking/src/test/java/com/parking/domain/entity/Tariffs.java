package com.parking.domain.entity;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;

/**
 * The tariff of the V7 migration, for unit tests: night 19:00 to 06:00 in Bogotá, minimum 1 500,
 * and Christmas 2026 as the only holiday.
 */
final class Tariffs {

    static final ZoneId BOGOTA = ZoneId.of("America/Bogota");

    private Tariffs() {
    }

    static Tariff initial() {
        return new Tariff(
                List.of(Rate.of(VehicleType.CAR, RateType.STANDARD, 3000),
                        Rate.of(VehicleType.CAR, RateType.NIGHT, 3500),
                        Rate.of(VehicleType.CAR, RateType.HOLIDAY, 4000),
                        Rate.of(VehicleType.MOTORCYCLE, RateType.STANDARD, 1200),
                        Rate.of(VehicleType.MOTORCYCLE, RateType.NIGHT, 1500),
                        Rate.of(VehicleType.MOTORCYCLE, RateType.HOLIDAY, 1800)),
                TariffSettings.of(LocalTime.of(19, 0), LocalTime.of(6, 0), 1500, BOGOTA),
                List.of(Holiday.of(LocalDate.of(2026, 12, 25), "Navidad")));
    }
}
