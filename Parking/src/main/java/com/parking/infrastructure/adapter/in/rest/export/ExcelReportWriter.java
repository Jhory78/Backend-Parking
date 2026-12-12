package com.parking.infrastructure.adapter.in.rest.export;

import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.WorkbookUtil;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * RF-52: writes a report as an Excel workbook (.xlsx): a "Resumen" sheet and one sheet per table, with real
 * numbers and dates (not text) so the data can be sorted, filtered and calculated with.
 */
@Component
public class ExcelReportWriter {

    static final String SUMMARY_SHEET = "Resumen";
    private static final int MAX_COLUMN_CHARS = 60;

    public byte[] write(ReportDocument report) {
        try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Styles styles = new Styles(workbook);
            summarySheet(workbook, styles, report);
            Set<String> sheetNames = new HashSet<>(Set.of(SUMMARY_SHEET));
            for (ReportDocument.Table table : report.tables()) {
                tableSheet(workbook.createSheet(uniqueName(table.title(), sheetNames)), styles, table);
            }
            workbook.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("Could not write the Excel report", e);
        }
    }

    private static void summarySheet(Workbook workbook, Styles styles, ReportDocument report) {
        Sheet sheet = workbook.createSheet(SUMMARY_SHEET);
        textCell(sheet.createRow(0), 0, report.title(), styles.title);
        textCell(sheet.createRow(1), 0, report.period(), null);
        textCell(sheet.createRow(2), 0, report.generated(), null);

        Row header = sheet.createRow(4);
        textCell(header, 0, "Indicador", styles.header);
        textCell(header, 1, "Valor", styles.header);
        int rowIndex = 5;
        for (ReportDocument.SummaryItem item : report.summary()) {
            Row row = sheet.createRow(rowIndex++);
            textCell(row, 0, item.label(), null);
            valueCell(row, 1, item.value(), styles, false);
        }
        sheet.setColumnWidth(0, 40 * 256);
        sheet.setColumnWidth(1, 30 * 256);
    }

    private static void tableSheet(Sheet sheet, Styles styles, ReportDocument.Table table) {
        int[] widths = new int[table.columns().size()];
        Row header = sheet.createRow(0);
        for (int column = 0; column < table.columns().size(); column++) {
            textCell(header, column, table.columns().get(column), styles.header);
            widths[column] = table.columns().get(column).length();
        }

        int rowIndex = 1;
        for (List<ReportCell> values : table.rows()) {
            writeRow(sheet.createRow(rowIndex++), values, styles, false, widths);
        }
        if (!table.rows().isEmpty()) {
            sheet.setAutoFilter(new CellRangeAddress(0, rowIndex - 1, 0, table.columns().size() - 1));
        }
        if (table.footer() != null) {
            writeRow(sheet.createRow(rowIndex), table.footer(), styles, true, widths);
        }

        sheet.createFreezePane(0, 1);
        for (int column = 0; column < widths.length; column++) {
            sheet.setColumnWidth(column, (Math.min(widths[column], MAX_COLUMN_CHARS) + 3) * 256);
        }
    }

    private static void writeRow(Row row, List<ReportCell> values, Styles styles, boolean total, int[] widths) {
        for (int column = 0; column < values.size(); column++) {
            ReportCell value = values.get(column);
            valueCell(row, column, value, styles, total);
            widths[column] = Math.max(widths[column], value.text().length());
        }
    }

    private static void valueCell(Row row, int column, ReportCell value, Styles styles, boolean total) {
        Cell cell = row.createCell(column);
        cell.setCellStyle(styles.of(value.kind(), total));
        if (value.isEmpty()) {
            return;
        }
        switch (value.kind()) {
            case TEXT -> cell.setCellValue(value.value().toString());
            case INTEGER, DECIMAL, MONEY, PERCENT -> cell.setCellValue(((Number) value.value()).doubleValue());
            case DATE -> cell.setCellValue((LocalDate) value.value());
            case DATE_TIME -> cell.setCellValue((LocalDateTime) value.value());
        }
    }

    private static void textCell(Row row, int column, String text, CellStyle style) {
        Cell cell = row.createCell(column);
        cell.setCellValue(text);
        if (style != null) {
            cell.setCellStyle(style);
        }
    }

    /** Excel allows 31 characters and no repeated names. */
    private static String uniqueName(String title, Set<String> used) {
        String base = WorkbookUtil.createSafeSheetName(title);
        String name = base;
        for (int i = 2; !used.add(name); i++) {
            String suffix = " " + i;
            name = base.substring(0, Math.min(base.length(), 31 - suffix.length())) + suffix;
        }
        return name;
    }

    /** One style per kind of value, normal and bold (totals row); a workbook has a limited number of styles. */
    private static final class Styles {
        final CellStyle title;
        final CellStyle header;
        private final Map<ReportCell.Kind, CellStyle> normal = new EnumMap<>(ReportCell.Kind.class);
        private final Map<ReportCell.Kind, CellStyle> bold = new EnumMap<>(ReportCell.Kind.class);

        Styles(Workbook workbook) {
            Font titleFont = workbook.createFont();
            titleFont.setBold(true);
            titleFont.setFontHeightInPoints((short) 14);
            title = workbook.createCellStyle();
            title.setFont(titleFont);

            Font headerFont = workbook.createFont();
            headerFont.setBold(true);
            headerFont.setColor(IndexedColors.WHITE.getIndex());
            header = workbook.createCellStyle();
            header.setFont(headerFont);
            header.setFillForegroundColor(IndexedColors.GREY_80_PERCENT.getIndex());
            header.setFillPattern(FillPatternType.SOLID_FOREGROUND);

            Font boldFont = workbook.createFont();
            boldFont.setBold(true);
            for (ReportCell.Kind kind : ReportCell.Kind.values()) {
                normal.put(kind, style(workbook, kind, null));
                CellStyle totalStyle = style(workbook, kind, boldFont);
                totalStyle.setBorderTop(BorderStyle.THIN);
                bold.put(kind, totalStyle);
            }
        }

        CellStyle of(ReportCell.Kind kind, boolean total) {
            return (total ? bold : normal).get(kind);
        }

        private static CellStyle style(Workbook workbook, ReportCell.Kind kind, Font font) {
            CellStyle style = workbook.createCellStyle();
            if (font != null) {
                style.setFont(font);
            }
            String format = switch (kind) {
                case TEXT -> null;
                case INTEGER -> "#,##0";
                case DECIMAL -> "#,##0.00";
                case MONEY -> "\"$\" #,##0";
                case PERCENT -> "0.0\" %\"";
                case DATE -> "dd/mm/yyyy";
                case DATE_TIME -> "dd/mm/yyyy hh:mm";
            };
            if (format != null) {
                style.setDataFormat(workbook.createDataFormat().getFormat(format));
            }
            if (kind.isNumeric()) {
                style.setAlignment(HorizontalAlignment.RIGHT);
            }
            return style;
        }
    }
}
