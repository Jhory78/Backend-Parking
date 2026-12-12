package com.parking.infrastructure.adapter.in.rest.export;

import com.parking.domain.entity.PaymentMethod;
import com.parking.domain.entity.PaymentStatus;
import com.parking.domain.entity.VehicleType;
import com.parking.domain.report.IncomeReport;
import com.parking.domain.report.OccupancyReport;
import com.parking.domain.report.VehiclesReport;
import org.springframework.stereotype.Component;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static com.parking.infrastructure.adapter.in.rest.export.ReportCell.date;
import static com.parking.infrastructure.adapter.in.rest.export.ReportCell.dateTime;
import static com.parking.infrastructure.adapter.in.rest.export.ReportCell.decimal;
import static com.parking.infrastructure.adapter.in.rest.export.ReportCell.integer;
import static com.parking.infrastructure.adapter.in.rest.export.ReportCell.money;
import static com.parking.infrastructure.adapter.in.rest.export.ReportCell.percent;
import static com.parking.infrastructure.adapter.in.rest.export.ReportCell.text;

/** Turns each report (RF-48 to RF-50) into the document that is exported (RF-51, RF-52), in Spanish. */
@Component
public class ReportDocuments {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DAY_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private static final Map<VehicleType, String> VEHICLE_TYPES = Map.of(
            VehicleType.CAR, "Carro", VehicleType.MOTORCYCLE, "Moto");
    private static final Map<PaymentMethod, String> PAYMENT_METHODS = Map.of(
            PaymentMethod.CASH, "Efectivo", PaymentMethod.CARD, "Tarjeta", PaymentMethod.TRANSFER, "Transferencia");
    private static final Map<PaymentStatus, String> PAYMENT_STATUSES = Map.of(
            PaymentStatus.PAID, "Pagado", PaymentStatus.PENDING, "Pendiente", PaymentStatus.NO_CHARGE, "Sin cobro");
    private static final Map<DayOfWeek, String> WEEKDAYS = Map.of(
            DayOfWeek.MONDAY, "Lunes", DayOfWeek.TUESDAY, "Martes", DayOfWeek.WEDNESDAY, "Miércoles",
            DayOfWeek.THURSDAY, "Jueves", DayOfWeek.FRIDAY, "Viernes", DayOfWeek.SATURDAY, "Sábado",
            DayOfWeek.SUNDAY, "Domingo");

    // ── RF-48 ───────────────────────────────────────────────────────

    public ReportDocument income(IncomeReport report) {
        long total = report.total().amount();
        List<ReportDocument.SummaryItem> summary = new ArrayList<>();
        summary.add(new ReportDocument.SummaryItem("Total recibido", money(total)));
        summary.add(new ReportDocument.SummaryItem("Pagos", integer(report.total().payments())));
        report.byVehicleType().forEach(item -> summary.add(
                new ReportDocument.SummaryItem("Recibido por " + plural(item.vehicleType()), money(item.amount()))));
        summary.add(new ReportDocument.SummaryItem("Pagos anulados (no suman)", money(report.voided().amount())));

        List<String> dayColumns = new ArrayList<>(List.of("Día"));
        Arrays.stream(VehicleType.values()).forEach(type -> dayColumns.add(capitalized(plural(type))));
        dayColumns.addAll(List.of("Pagos", "Total"));
        List<List<ReportCell>> dayRows = report.days().stream()
                .map(day -> {
                    List<ReportCell> row = new ArrayList<>(List.of(date(day.date())));
                    day.byVehicleType().forEach(item -> row.add(money(item.amount())));
                    row.add(integer(day.payments()));
                    row.add(money(day.amount()));
                    return row;
                })
                .toList();
        List<ReportCell> dayFooter = new ArrayList<>(List.of(text("Total")));
        report.byVehicleType().forEach(item -> dayFooter.add(money(item.amount())));
        dayFooter.add(integer(report.total().payments()));
        dayFooter.add(money(total));

        List<List<ReportCell>> methodRows = report.byPaymentMethod().stream()
                .map(item -> List.of(text(PAYMENT_METHODS.get(item.method())), integer(item.payments()),
                        money(item.amount()), percent(share(item.amount(), total))))
                .toList();
        List<List<ReportCell>> typeRows = report.byVehicleType().stream()
                .map(item -> List.of(text(VEHICLE_TYPES.get(item.vehicleType())), integer(item.payments()),
                        money(item.amount()), percent(share(item.amount(), total))))
                .toList();

        return new ReportDocument("Reporte de ingresos económicos", fileName("ingresos", report.from(), report.to()),
                period(report.from(), report.to()), generated(report.generatedAt(), report.timeZone()), summary,
                List.of(
                        new ReportDocument.Table("Ingresos por día", dayColumns, dayRows, dayFooter),
                        new ReportDocument.Table("Por forma de pago", List.of("Forma de pago", "Pagos", "Monto", "%"),
                                methodRows),
                        new ReportDocument.Table("Por tipo de vehículo", List.of("Tipo", "Pagos", "Monto", "%"),
                                typeRows)));
    }

    // ── RF-49 ───────────────────────────────────────────────────────

    public ReportDocument vehicles(VehiclesReport report) {
        ZoneId zone = ZoneId.of(report.timeZone());
        List<ReportDocument.SummaryItem> summary = List.of(
                new ReportDocument.SummaryItem("Vehículos atendidos", integer(report.totalEntries())),
                new ReportDocument.SummaryItem("Placas distintas", integer(report.uniqueVehicles())),
                new ReportDocument.SummaryItem("Siguen dentro", integer(report.stillInside())),
                new ReportDocument.SummaryItem("Estadía promedio (min)", integer(report.averageStayMinutes())),
                new ReportDocument.SummaryItem("Ingresos cancelados (no cuentan)", integer(report.cancelledEntries())));

        List<List<ReportCell>> typeRows = report.byVehicleType().stream()
                .map(item -> List.of(text(VEHICLE_TYPES.get(item.vehicleType())), integer(item.entries()),
                        integer(item.uniqueVehicles()), percent(item.percentage()),
                        integer(item.averageStayMinutes())))
                .toList();

        List<String> dayColumns = new ArrayList<>(List.of("Día"));
        Arrays.stream(VehicleType.values()).forEach(type -> dayColumns.add(capitalized(plural(type))));
        dayColumns.add("Total");
        List<List<ReportCell>> dayRows = report.days().stream()
                .map(day -> {
                    List<ReportCell> row = new ArrayList<>(List.of(date(day.date())));
                    day.byVehicleType().forEach(item -> row.add(integer(item.entries())));
                    row.add(integer(day.entries()));
                    return row;
                })
                .toList();
        List<ReportCell> dayFooter = new ArrayList<>(List.of(text("Total")));
        report.byVehicleType().forEach(item -> dayFooter.add(integer(item.entries())));
        dayFooter.add(integer(report.totalEntries()));

        List<List<ReportCell>> detailRows = report.entries().stream()
                .map(entry -> List.of(text(entry.plate()), text(VEHICLE_TYPES.get(entry.vehicleType())),
                        text(entry.space()), dateTime(local(entry.entryTime(), zone)),
                        entry.exitTime() == null ? text("Dentro") : dateTime(local(entry.exitTime(), zone)),
                        integer(entry.durationMinutes()), money(entry.amountCharged()),
                        text(PAYMENT_STATUSES.get(entry.paymentStatus()))))
                .toList();

        return new ReportDocument("Reporte de vehículos atendidos", fileName("vehiculos", report.from(), report.to()),
                period(report.from(), report.to()), generated(report.generatedAt(), report.timeZone()), summary,
                List.of(
                        new ReportDocument.Table("Por tipo de vehículo",
                                List.of("Tipo", "Vehículos", "Placas distintas", "%", "Estadía promedio (min)"),
                                typeRows),
                        new ReportDocument.Table("Vehículos por día", dayColumns, dayRows, dayFooter),
                        new ReportDocument.Table("Detalle de vehículos",
                                List.of("Placa", "Tipo", "Plaza", "Ingreso", "Salida", "Minutos", "Cobro", "Pago"),
                                detailRows)));
    }

    // ── RF-50 ───────────────────────────────────────────────────────

    public ReportDocument occupancy(OccupancyReport report) {
        String peakHours = report.peakHours().stream().map(ReportDocuments::hour).collect(Collectors.joining(", "));
        List<ReportDocument.SummaryItem> summary = List.of(
                new ReportDocument.SummaryItem("Plazas (base de los porcentajes)", integer(report.totalSpaces())),
                new ReportDocument.SummaryItem("Horas pico", text(peakHours.isEmpty() ? null : peakHours)),
                new ReportDocument.SummaryItem("Días de mayor afluencia", text(report.busiestDays().isEmpty() ? null
                        : report.busiestDays().stream().map(DAY::format).collect(Collectors.joining(", ")))),
                new ReportDocument.SummaryItem("Día de la semana más concurrido",
                        text(report.busiestWeekday() == null ? null : WEEKDAYS.get(report.busiestWeekday()))));

        List<List<ReportCell>> hourRows = report.byHour().stream()
                .map(hour -> List.of(text(hour(hour.hour()) + " - " + hour((hour.hour() + 1) % 24)),
                        integer(hour.entries()), decimal(hour.averageVehicles()), percent(hour.averageOccupancy())))
                .toList();
        List<List<ReportCell>> weekdayRows = report.byWeekday().stream()
                .map(day -> List.of(text(WEEKDAYS.get(day.dayOfWeek())), integer(day.days()), integer(day.entries()),
                        decimal(day.averageEntries()), percent(day.averageOccupancy())))
                .toList();
        List<List<ReportCell>> dayRows = report.days().stream()
                .map(day -> List.of(date(day.date()), integer(day.entries()), percent(day.averageOccupancy()),
                        integer(day.peakVehicles()), text(day.peakHour() == null ? null : hour(day.peakHour()))))
                .toList();

        return new ReportDocument("Reporte de ocupación", fileName("ocupacion", report.from(), report.to()),
                period(report.from(), report.to()), generated(report.generatedAt(), report.timeZone()), summary,
                List.of(
                        new ReportDocument.Table("Ocupación por hora del día",
                                List.of("Hora", "Llegadas", "Vehículos promedio", "Ocupación promedio"), hourRows),
                        new ReportDocument.Table("Por día de la semana",
                                List.of("Día", "Días en el período", "Llegadas", "Llegadas por día",
                                        "Ocupación promedio"), weekdayRows),
                        new ReportDocument.Table("Ocupación por día",
                                List.of("Día", "Llegadas", "Ocupación promedio", "Máx. simultáneos", "Hora pico"),
                                dayRows)));
    }

    // ── Helpers ─────────────────────────────────────────────────────

    private static String fileName(String kind, LocalDate from, LocalDate to) {
        return "reporte-%s_%s_%s".formatted(kind, from, to);
    }

    private static String period(LocalDate from, LocalDate to) {
        return from.equals(to) ? "Día " + DAY.format(from) : "Del %s al %s".formatted(DAY.format(from), DAY.format(to));
    }

    private static String generated(Instant at, String timeZone) {
        return "Generado el %s (%s)".formatted(DAY_TIME.format(local(at, ZoneId.of(timeZone))), timeZone);
    }

    private static LocalDateTime local(Instant instant, ZoneId zone) {
        return LocalDateTime.ofInstant(instant, zone);
    }

    private static String hour(int hour) {
        return "%02d:00".formatted(hour);
    }

    private static String plural(VehicleType type) {
        return type == VehicleType.CAR ? "carros" : "motos";
    }

    private static String capitalized(String text) {
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    private static double share(long part, long whole) {
        return whole == 0 ? 0 : Math.round(part * 1000.0 / whole) / 10.0;
    }
}
