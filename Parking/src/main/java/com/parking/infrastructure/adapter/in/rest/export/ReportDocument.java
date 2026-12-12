package com.parking.infrastructure.adapter.in.rest.export;

import java.util.List;

/**
 * A report ready to be written as PDF (RF-51) or Excel (RF-52): the same content for both formats.
 *
 * @param fileName   without extension, e.g. {@code reporte-ingresos_2026-12-01_2026-12-31}.
 * @param period     e.g. "Del 01/12/2026 al 31/12/2026".
 * @param generated  e.g. "Generado el 09/12/2026 10:00 (America/Bogota)".
 * @param summary    the headline figures.
 */
public record ReportDocument(String title, String fileName, String period, String generated,
                             List<SummaryItem> summary, List<Table> tables) {

    public record SummaryItem(String label, ReportCell value) {
    }

    /**
     * @param footer null when the table has no totals row; otherwise one cell per column.
     */
    public record Table(String title, List<String> columns, List<List<ReportCell>> rows, List<ReportCell> footer) {

        public Table(String title, List<String> columns, List<List<ReportCell>> rows) {
            this(title, columns, rows, null);
        }
    }
}
