package com.parking.infrastructure.adapter.in.rest.export;

import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.HeaderFooter;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.springframework.stereotype.Component;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.util.List;

/** RF-51: writes a report as an A4 landscape PDF, ready to print or send. */
@Component
public class PdfReportWriter {

    private static final Color INK = new Color(0x1a, 0x1f, 0x2d);
    private static final Color MUTED = new Color(0x5f, 0x67, 0x7a);
    private static final Color ACCENT = new Color(0x00, 0x7c, 0x88);
    private static final Color HEADER_FILL = new Color(0x1a, 0x1f, 0x2d);
    private static final Color STRIPE = new Color(0xf2, 0xf4, 0xf7);
    private static final Color RULE = new Color(0xd5, 0xd9, 0xe0);

    private static final Font TITLE = new Font(Font.HELVETICA, 18, Font.BOLD, INK);
    private static final Font SUBTITLE = new Font(Font.HELVETICA, 10, Font.NORMAL, MUTED);
    private static final Font SECTION = new Font(Font.HELVETICA, 12, Font.BOLD, ACCENT);
    private static final Font LABEL = new Font(Font.HELVETICA, 8, Font.NORMAL, MUTED);
    private static final Font FIGURE = new Font(Font.HELVETICA, 13, Font.BOLD, INK);
    private static final Font HEADER = new Font(Font.HELVETICA, 8, Font.BOLD, Color.WHITE);
    private static final Font BODY = new Font(Font.HELVETICA, 8.5f, Font.NORMAL, INK);
    private static final Font TOTAL = new Font(Font.HELVETICA, 8.5f, Font.BOLD, INK);

    private static final int SUMMARY_COLUMNS = 5;

    public byte[] write(ReportDocument report) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document pdf = new Document(PageSize.A4.rotate(), 36, 36, 36, 40);
        PdfWriter.getInstance(pdf, out);
        pdf.addTitle(report.title());
        pdf.addCreator("Parqueadero");

        HeaderFooter footer = new HeaderFooter(new Phrase(report.title() + " · " + report.period() + " · Página ", LABEL),
                true);
        footer.setAlignment(Element.ALIGN_RIGHT);
        footer.setBorder(Rectangle.NO_BORDER);
        pdf.setFooter(footer);

        pdf.open();
        pdf.add(new Paragraph(report.title(), TITLE));
        Paragraph subtitle = new Paragraph(report.period() + "  ·  " + report.generated(), SUBTITLE);
        subtitle.setSpacingAfter(12);
        pdf.add(subtitle);
        pdf.add(summary(report.summary()));
        for (ReportDocument.Table table : report.tables()) {
            Paragraph title = new Paragraph(table.title(), SECTION);
            title.setSpacingBefore(14);
            title.setSpacingAfter(6);
            pdf.add(title);
            pdf.add(table(table));
        }
        pdf.close();
        return out.toByteArray();
    }

    /** The headline figures as tiles: label above, value below. */
    private static PdfPTable summary(List<ReportDocument.SummaryItem> items) {
        int columns = Math.min(SUMMARY_COLUMNS, Math.max(1, items.size()));
        PdfPTable tiles = new PdfPTable(columns);
        tiles.setWidthPercentage(100);
        for (ReportDocument.SummaryItem item : items) {
            PdfPCell cell = new PdfPCell();
            cell.setBorderColor(RULE);
            cell.setPadding(8);
            cell.addElement(new Paragraph(item.label(), LABEL));
            cell.addElement(new Paragraph(item.value().text(), FIGURE));
            tiles.addCell(cell);
        }
        // An incomplete last row would not be drawn
        for (int i = items.size() % columns; i != 0 && i < columns; i++) {
            PdfPCell empty = new PdfPCell();
            empty.setBorder(Rectangle.NO_BORDER);
            tiles.addCell(empty);
        }
        return tiles;
    }

    private static PdfPTable table(ReportDocument.Table table) {
        PdfPTable pdfTable = new PdfPTable(table.columns().size());
        pdfTable.setWidthPercentage(100);
        // The header row is repeated on every page the table spans
        pdfTable.setHeaderRows(1);

        List<ReportCell> firstRow = table.rows().isEmpty() ? null : table.rows().getFirst();
        for (int column = 0; column < table.columns().size(); column++) {
            PdfPCell header = new PdfPCell(new Phrase(table.columns().get(column), HEADER));
            header.setBackgroundColor(HEADER_FILL);
            header.setBorderColor(HEADER_FILL);
            header.setPadding(5);
            header.setHorizontalAlignment(firstRow != null && firstRow.get(column).kind().isNumeric()
                    ? Element.ALIGN_RIGHT : Element.ALIGN_LEFT);
            pdfTable.addCell(header);
        }

        if (table.rows().isEmpty()) {
            PdfPCell empty = new PdfPCell(new Phrase("Sin datos en el período", BODY));
            empty.setColspan(table.columns().size());
            empty.setBorderColor(RULE);
            empty.setPadding(6);
            pdfTable.addCell(empty);
        }
        for (int row = 0; row < table.rows().size(); row++) {
            for (ReportCell value : table.rows().get(row)) {
                pdfTable.addCell(cell(value, BODY, row % 2 == 1 ? STRIPE : Color.WHITE));
            }
        }
        if (table.footer() != null) {
            for (ReportCell value : table.footer()) {
                PdfPCell cell = cell(value, TOTAL, Color.WHITE);
                cell.setBorderWidthTop(1.2f);
                cell.setBorderColorTop(INK);
                pdfTable.addCell(cell);
            }
        }
        return pdfTable;
    }

    private static PdfPCell cell(ReportCell value, Font font, Color background) {
        PdfPCell cell = new PdfPCell(new Phrase(value.text(), font));
        cell.setBackgroundColor(background);
        cell.setBorderColor(RULE);
        cell.setPadding(4.5f);
        cell.setHorizontalAlignment(value.kind().isNumeric() ? Element.ALIGN_RIGHT : Element.ALIGN_LEFT);
        return cell;
    }
}
