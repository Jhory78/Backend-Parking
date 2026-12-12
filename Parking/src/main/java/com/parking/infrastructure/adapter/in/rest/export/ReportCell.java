package com.parking.infrastructure.adapter.in.rest.export;

import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * One value of an exported report (RF-51, RF-52). Excel keeps its type (numbers and dates stay numbers and
 * dates, to calculate with them); the PDF prints {@link #text()}.
 *
 * @param value null for an empty cell.
 */
public record ReportCell(Object value, Kind kind) {

    public enum Kind {
        TEXT, INTEGER, DECIMAL, MONEY, PERCENT, DATE, DATE_TIME;

        public boolean isNumeric() {
            return this == INTEGER || this == DECIMAL || this == MONEY || this == PERCENT;
        }
    }

    private static final Locale COLOMBIA = Locale.forLanguageTag("es-CO");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    public static ReportCell text(String text) {
        return new ReportCell(text, Kind.TEXT);
    }

    public static ReportCell integer(Number value) {
        return new ReportCell(value, Kind.INTEGER);
    }

    public static ReportCell decimal(Number value) {
        return new ReportCell(value, Kind.DECIMAL);
    }

    /** Whole Colombian pesos. */
    public static ReportCell money(Number value) {
        return new ReportCell(value, Kind.MONEY);
    }

    /** Already a percentage: 75.0 is 75 %. */
    public static ReportCell percent(Number value) {
        return new ReportCell(value, Kind.PERCENT);
    }

    public static ReportCell date(LocalDate date) {
        return new ReportCell(date, Kind.DATE);
    }

    /** Local time of the parking lot. */
    public static ReportCell dateTime(LocalDateTime dateTime) {
        return new ReportCell(dateTime, Kind.DATE_TIME);
    }

    public boolean isEmpty() {
        return value == null;
    }

    /** As it reads in the PDF: {@code $ 9.000}, {@code 75,0 %}, {@code 01/12/2026}. Empty cells read "—". */
    public String text() {
        if (value == null) {
            return "—";
        }
        return switch (kind) {
            case TEXT -> value.toString();
            case INTEGER -> NumberFormat.getIntegerInstance(COLOMBIA).format(value);
            case DECIMAL -> decimals(2).format(value);
            case MONEY -> "$ " + NumberFormat.getIntegerInstance(COLOMBIA).format(value);
            case PERCENT -> decimals(1).format(value) + " %";
            case DATE -> DATE.format((LocalDate) value);
            case DATE_TIME -> DATE_TIME.format((LocalDateTime) value);
        };
    }

    private static NumberFormat decimals(int digits) {
        NumberFormat format = NumberFormat.getNumberInstance(COLOMBIA);
        format.setMinimumFractionDigits(digits);
        format.setMaximumFractionDigits(digits);
        return format;
    }
}
