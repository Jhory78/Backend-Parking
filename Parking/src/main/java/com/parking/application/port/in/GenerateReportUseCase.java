package com.parking.application.port.in;

import com.parking.domain.report.IncomeReport;
import com.parking.domain.report.OccupancyReport;
import com.parking.domain.report.VehiclesReport;

import java.time.LocalDate;

/**
 * Reports of the administrator (RF-48 to RF-50). {@code from} and {@code to} are days in the time zone of the
 * parking lot, both included; the period cannot start in the future or last more than a year.
 *
 * @throws com.parking.domain.exception.FieldValidationException when the period is not valid.
 */
public interface GenerateReportUseCase {

    /** RF-48: money received, by day, vehicle type and payment method. */
    IncomeReport incomeReport(LocalDate from, LocalDate to);

    /** RF-49: how many vehicles were served and which ones, by day and vehicle type. */
    VehiclesReport vehiclesReport(LocalDate from, LocalDate to);

    /** RF-50: occupancy by hour, weekday and day, with the peak hours and the busiest days. */
    OccupancyReport occupancyReport(LocalDate from, LocalDate to);
}
