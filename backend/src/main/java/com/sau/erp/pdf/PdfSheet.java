package com.sau.erp.pdf;

import com.lowagie.text.Chunk;
import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.BaseFont;
import com.lowagie.text.pdf.ColumnText;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfPageEventHelper;
import com.lowagie.text.pdf.PdfWriter;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;

/** A4 sayfa, Türkçe karakter içeren gömülü yazı tipi ve ortak tablo görünümü. */
final class PdfSheet {

    private static final Color INK = new Color(18, 38, 63);
    private static final Color MUTED = new Color(92, 110, 130);
    private static final Color LINE = new Color(214, 221, 230);
    private static final Color HEAD = new Color(240, 244, 249);

    private static final BaseFont REGULAR = font("DejaVuSans.ttf");
    private static final BaseFont BOLD = font("DejaVuSans-Bold.ttf");

    static final Font TITLE = new Font(BOLD, 15, Font.NORMAL, INK);
    static final Font STRONG = new Font(BOLD, 8.5f, Font.NORMAL, INK);
    static final Font BODY = new Font(REGULAR, 8.5f, Font.NORMAL, INK);
    static final Font SMALL = new Font(REGULAR, 7.5f, Font.NORMAL, MUTED);

    private final ByteArrayOutputStream out = new ByteArrayOutputStream();
    private final Document document = new Document(PageSize.A4, 36, 36, 36, 48);

    PdfSheet(String title, String footer) {
        PdfWriter writer = PdfWriter.getInstance(document, out);
        writer.setPageEvent(new Footer(footer));
        document.addTitle(title);
        document.open();
    }

    PdfSheet add(Element element) {
        document.add(element);
        return this;
    }

    PdfSheet text(String value, Font font, float spacingAfter) {
        Paragraph p = new Paragraph(value, font);
        p.setSpacingAfter(spacingAfter);
        return add(p);
    }

    byte[] bytes() {
        document.close();
        return out.toByteArray();
    }

    // ------------------------------------------------------------------ tablo

    static PdfPTable table(float... widths) {
        PdfPTable t = new PdfPTable(widths);
        t.setWidthPercentage(100);
        t.setSpacingAfter(12);
        return t;
    }

    static void header(PdfPTable t, String... labels) {
        for (String l : labels) {
            boolean right = l.startsWith(">");
            PdfPCell c = cell(right ? l.substring(1) : l, STRONG, right);
            c.setBackgroundColor(HEAD);
            t.addCell(c);
        }
        t.setHeaderRows(1);
    }

    static PdfPCell cell(String value, Font font, boolean right) {
        PdfPCell c = new PdfPCell(new Phrase(value == null ? "" : value, font));
        c.setBorder(Rectangle.BOTTOM);
        c.setBorderColor(LINE);
        c.setPadding(5);
        c.setHorizontalAlignment(right ? Element.ALIGN_RIGHT : Element.ALIGN_LEFT);
        return c;
    }

    /** Kenarlıksız, birden çok satırlı blok (taraf bilgileri). İlk satır kalın yazılır. */
    static PdfPCell block(boolean right, String... lines) {
        Phrase p = new Phrase();
        boolean first = true;
        for (String l : lines) {
            if (l == null || l.isBlank()) {
                continue;
            }
            p.add(new Chunk((first ? "" : "\n") + l, first ? STRONG : BODY));
            first = false;
        }
        PdfPCell c = new PdfPCell(p);
        c.setBorder(Rectangle.NO_BORDER);
        c.setPadding(0);
        c.setPaddingBottom(4);
        c.setLeading(0, 1.45f);
        c.setHorizontalAlignment(right ? Element.ALIGN_RIGHT : Element.ALIGN_LEFT);
        return c;
    }

    private static BaseFont font(String file) {
        try (InputStream in = PdfSheet.class.getResourceAsStream("/fonts/" + file)) {
            return BaseFont.createFont(file, BaseFont.IDENTITY_H, BaseFont.EMBEDDED, true, in.readAllBytes(), null);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (DocumentException e) {
            throw new IllegalStateException("Yazı tipi yüklenemedi: " + file, e);
        }
    }

    private static final class Footer extends PdfPageEventHelper {
        private final String text;

        private Footer(String text) {
            this.text = text;
        }

        @Override
        public void onEndPage(PdfWriter writer, Document document) {
            ColumnText.showTextAligned(writer.getDirectContent(), Element.ALIGN_LEFT, new Phrase(text, SMALL),
                    document.left(), 26, 0);
            ColumnText.showTextAligned(writer.getDirectContent(), Element.ALIGN_RIGHT,
                    new Phrase("Sayfa " + writer.getPageNumber(), SMALL), document.right(), 26, 0);
        }
    }
}
