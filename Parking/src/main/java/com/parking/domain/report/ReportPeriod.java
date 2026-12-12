package com.parking.domain.report;

import com.parking.domain.exception.FieldValidationException;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.stream.Stream;

/**
 * Days covered by a report (RF-48 to RF-50), both included, in the time zone of the parking lot.
 *
 * @param from first day.
 * @param to   last day.
 */
public record ReportPeriod(LocalDate from, LocalDate to, ZoneId zone) {

    public static final int MAX_DAYS = 366;

    /**
     * @param today the current date in {@code zone}: a report cannot start in the future.
     * @throws FieldValidationException when a date is missing, the period is reversed, starts in the future
     *                                  or is longer than {@link #MAX_DAYS}.
     */
    public static ReportPeriod of(LocalDate from, LocalDate to, ZoneId zone, LocalDate today) {
        if (from == null) {
            throw new FieldValidationException("from", "La fecha inicial es obligatoria");
        }
        if (to == null) {
            throw new FieldValidationException("to", "La fecha final es obligatoria");
        }
        if (from.isAfter(to)) {
            throw new FieldValidationException("from", "La fecha inicial no puede ser posterior a la final");
        }
        if (from.isAfter(today)) {
            throw new FieldValidationException("from", "La fecha inicial no puede ser futura");
        }
        if (ChronoUnit.DAYS.between(from, to) + 1 > MAX_DAYS) {
            throw new FieldValidationException("to", "El período no puede superar %d días".formatted(MAX_DAYS));
        }
        return new ReportPeriod(from, to, zone);
    }

    /** First instant of {@link #from}. */
    public Instant start() {
        return from.atStartOfDay(zone).toInstant();
    }

    /** First instant after {@link #to}: exclusive. */
    public Instant end() {
        return to.plusDays(1).atStartOfDay(zone).toInstant();
    }

    public List<LocalDate> days() {
        return Stream.iterate(from, day -> !day.isAfter(to), day -> day.plusDays(1)).toList();
    }

    public LocalDate dateOf(Instant instant) {
        return instant.atZone(zone).toLocalDate();
    }
}
