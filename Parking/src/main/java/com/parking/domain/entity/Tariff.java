package com.parking.domain.entity;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The tariff in force (RF-27) and how a stay is charged (RF-28).
 * <p>
 * Rules agreed with the team:
 * <ul>
 *     <li>Every started hour is charged as a whole one: 1 h 05 min are 2 hours.</li>
 *     <li>The rate is chosen by the end of the charged time, in the tariff zone: holiday, else night, else
 *     standard. The whole stay is charged with it. Since RF-56 that end is the payment, made before the exit.</li>
 *     <li>If the result is below the minimum charge, the minimum is charged (RF-39).</li>
 * </ul>
 */
public record Tariff(List<Rate> rates, TariffSettings settings, List<Holiday> holidays) {

    private static final long SECONDS_PER_HOUR = 3600;

    public Tariff {
        rates = List.copyOf(rates);
        holidays = holidays.stream().sorted(Comparator.comparing(Holiday::getDate)).toList();
    }

    public RateType rateTypeAt(Instant time) {
        ZonedDateTime local = time.atZone(settings.zone());
        if (holidayDates().contains(local.toLocalDate())) {
            return RateType.HOLIDAY;
        }
        if (settings.isNight(local.toLocalTime())) {
            return RateType.NIGHT;
        }
        return RateType.STANDARD;
    }

    public long hourlyRate(VehicleType vehicleType, RateType rateType) {
        return rates.stream()
                .filter(rate -> rate.getVehicleType() == vehicleType && rate.getRateType() == rateType)
                .findFirst()
                .map(Rate::getHourlyRate)
                .orElseThrow(() -> new IllegalStateException(
                        "No %s rate configured for %s".formatted(rateType, vehicleType)));
    }

    public Charge charge(VehicleType vehicleType, Instant entryTime, Instant exitTime) {
        RateType rateType = rateTypeAt(exitTime);
        long hourlyRate = hourlyRate(vehicleType, rateType);
        int billedHours = billedHours(entryTime, exitTime);

        long amount = hourlyRate * billedHours;
        boolean minimumApplied = amount < settings.getMinimumCharge();
        return new Charge(rateType, hourlyRate, billedHours, minimumApplied,
                minimumApplied ? settings.getMinimumCharge() : amount);
    }

    /**
     * RF-56: time after a payment, when the vehicle did not leave within the grace time. Every started hour since
     * {@code paidAt} at the rate in force at {@code until}; the minimum charge was already paid with the stay.
     */
    public Charge extraCharge(VehicleType vehicleType, Instant paidAt, Instant until) {
        RateType rateType = rateTypeAt(until);
        long hourlyRate = hourlyRate(vehicleType, rateType);
        int billedHours = billedHours(paidAt, until);
        return new Charge(rateType, hourlyRate, billedHours, false, hourlyRate * billedHours);
    }

    /** Holidays on or after {@code date}, in order. */
    public List<Holiday> holidaysFrom(LocalDate date) {
        return holidays.stream().filter(holiday -> !holiday.getDate().isBefore(date)).toList();
    }

    static int billedHours(Instant entryTime, Instant exitTime) {
        long seconds = Duration.between(entryTime, exitTime).toSeconds();
        if (seconds < 0) {
            throw new IllegalArgumentException("Exit time is before the entry time");
        }
        return Math.toIntExact((seconds + SECONDS_PER_HOUR - 1) / SECONDS_PER_HOUR);
    }

    private Set<LocalDate> holidayDates() {
        return holidays.stream().map(Holiday::getDate).collect(Collectors.toSet());
    }
}
