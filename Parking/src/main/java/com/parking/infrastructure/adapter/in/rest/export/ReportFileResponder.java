package com.parking.infrastructure.adapter.in.rest.export;

import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

import java.util.function.Supplier;

/** Answers a download of a report (RF-51, RF-52) or a shift closing (RF-53) as a PDF or Excel file. */
@Component
@RequiredArgsConstructor
public class ReportFileResponder {

    private final PdfReportWriter pdfWriter;
    private final ExcelReportWriter excelWriter;

    /**
     * The format is checked first, so a wrong one is reported without building the document.
     *
     * @param rawFormat {@code pdf} or {@code xlsx}.
     */
    public ResponseEntity<byte[]> respond(String rawFormat, Supplier<ReportDocument> document) {
        ExportFormat format = ExportFormat.parse(rawFormat);
        ReportDocument built = document.get();
        byte[] file = format == ExportFormat.PDF ? pdfWriter.write(built) : excelWriter.write(built);
        String fileName = built.fileName() + "." + format.extension();
        return ResponseEntity.ok()
                .contentType(format.mediaType())
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(fileName).build().toString())
                .body(file);
    }
}
