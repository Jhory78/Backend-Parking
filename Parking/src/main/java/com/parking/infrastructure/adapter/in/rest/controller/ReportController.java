package com.parking.infrastructure.adapter.in.rest.controller;

import com.parking.application.port.in.GenerateReportUseCase;
import com.parking.domain.report.IncomeReport;
import com.parking.domain.report.OccupancyReport;
import com.parking.domain.report.VehiclesReport;
import com.parking.infrastructure.adapter.in.rest.export.ExcelReportWriter;
import com.parking.infrastructure.adapter.in.rest.export.ExportFormat;
import com.parking.infrastructure.adapter.in.rest.export.PdfReportWriter;
import com.parking.infrastructure.adapter.in.rest.export.ReportDocument;
import com.parking.infrastructure.adapter.in.rest.export.ReportDocuments;
import com.parking.infrastructure.utils.constants.ApiRoutes;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.function.Supplier;

/**
 * Reports of the administrator (RF-48 to RF-50, Sprint 5) and their export to PDF and Excel (RF-51, RF-52).
 * {@code from} and {@code to} are {@code YYYY-MM-DD} days in the time zone of the parking lot, both included.
 * <p>
 * The reports are returned as they are: they are immutable read-only values built for showing, with no JPA
 * entities inside, so a separate DTO would only copy them.
 */
@RestController
@RequestMapping(ApiRoutes.REPORTS)
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class ReportController {

    private final GenerateReportUseCase generateReportUseCase;
    private final ReportDocuments documents;
    private final PdfReportWriter pdfWriter;
    private final ExcelReportWriter excelWriter;

    /** RF-48: money received, by day, vehicle type and payment method. */
    @GetMapping(ApiRoutes.REPORTS_INCOME)
    public IncomeReport incomeReport(@RequestParam(required = false) LocalDate from,
                                     @RequestParam(required = false) LocalDate to) {
        return generateReportUseCase.incomeReport(from, to);
    }

    /** RF-49: vehicles served, by day and vehicle type, with the detail of each one. */
    @GetMapping(ApiRoutes.REPORTS_VEHICLES)
    public VehiclesReport vehiclesReport(@RequestParam(required = false) LocalDate from,
                                         @RequestParam(required = false) LocalDate to) {
        return generateReportUseCase.vehiclesReport(from, to);
    }

    /** RF-50: occupancy by hour, weekday and day; peak hours and busiest days. */
    @GetMapping(ApiRoutes.REPORTS_OCCUPANCY)
    public OccupancyReport occupancyReport(@RequestParam(required = false) LocalDate from,
                                           @RequestParam(required = false) LocalDate to) {
        return generateReportUseCase.occupancyReport(from, to);
    }

    /** RF-51, RF-52: the income report as a file; {@code format} is {@code pdf} or {@code xlsx}. */
    @GetMapping(ApiRoutes.REPORTS_INCOME_EXPORT)
    public ResponseEntity<byte[]> exportIncomeReport(@RequestParam(required = false) LocalDate from,
                                                     @RequestParam(required = false) LocalDate to,
                                                     @RequestParam(required = false) String format) {
        return export(format, () -> documents.income(generateReportUseCase.incomeReport(from, to)));
    }

    @GetMapping(ApiRoutes.REPORTS_VEHICLES_EXPORT)
    public ResponseEntity<byte[]> exportVehiclesReport(@RequestParam(required = false) LocalDate from,
                                                       @RequestParam(required = false) LocalDate to,
                                                       @RequestParam(required = false) String format) {
        return export(format, () -> documents.vehicles(generateReportUseCase.vehiclesReport(from, to)));
    }

    @GetMapping(ApiRoutes.REPORTS_OCCUPANCY_EXPORT)
    public ResponseEntity<byte[]> exportOccupancyReport(@RequestParam(required = false) LocalDate from,
                                                        @RequestParam(required = false) LocalDate to,
                                                        @RequestParam(required = false) String format) {
        return export(format, () -> documents.occupancy(generateReportUseCase.occupancyReport(from, to)));
    }

    /** The format is checked first, so a wrong one is reported without generating the report. */
    private ResponseEntity<byte[]> export(String rawFormat, Supplier<ReportDocument> report) {
        ExportFormat format = ExportFormat.parse(rawFormat);
        ReportDocument document = report.get();
        byte[] file = format == ExportFormat.PDF ? pdfWriter.write(document) : excelWriter.write(document);
        String fileName = document.fileName() + "." + format.extension();
        return ResponseEntity.ok()
                .contentType(format.mediaType())
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(fileName).build().toString())
                .body(file);
    }
}
