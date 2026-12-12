package com.parking.application.port.in;

import com.parking.domain.entity.TariffOverview;
import com.parking.domain.entity.VehicleType;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * RF-35 to RF-39: the administrator configures the tariff. Changes apply to the exits from then on; charges
 * already calculated keep their values. Every change is recorded in the audit log with the old and new values.
 * Each method returns the tariff as it is after the change.
 */
public interface ConfigureTariffUseCase {

    /** RF-35 (car), RF-36 (motorcycle), and the night (RF-37) and holiday (RF-38) values of the type. */
    TariffOverview updateVehicleRates(VehicleType vehicleType, long standard, long night, long holiday);

    /**
     * RF-37: the night range, in local time. It may cross midnight.
     *
     * @throws com.parking.domain.exception.FieldValidationException when it starts and ends at the same time.
     */
    TariffOverview updateNightRange(LocalTime nightStart, LocalTime nightEnd);

    /** RF-39 */
    TariffOverview updateMinimumCharge(long minimumCharge);

    /**
     * RF-38
     *
     * @throws com.parking.domain.exception.HolidayAlreadyExistsException when the date is already a holiday.
     */
    TariffOverview addHoliday(LocalDate date, String name);

    /**
     * RF-38
     *
     * @throws com.parking.domain.exception.HolidayNotFoundException when the date is not a holiday.
     */
    TariffOverview removeHoliday(LocalDate date);
}
