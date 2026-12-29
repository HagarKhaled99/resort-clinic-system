package com.resortclinic.backend.paper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.List;
import java.util.Locale;

import com.openhtmltopdf.pdfboxout.PdfRendererBuilder;

/**
 * The clinic's A4 paper: logo, clinic, page numbers, fonts and the small building blocks. Used by the prescription and the
 * medical report, so they look the same. Every text goes through {@link #esc}.
 */
public final class Paper {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH);

    private static final String CSS = """
            @page { size: A4; margin: 16mm 16mm 20mm 16mm;
                    @bottom-left { content: "%s"; font-family: 'DejaVu Sans'; font-size: 7.5pt; color: #5b6b7a; }
                    @bottom-right { content: "Page " counter(page) " of " counter(pages); font-family: 'DejaVu Sans'; font-size: 7.5pt; color: #5b6b7a; } }
            body { font-family: 'DejaVu Sans', Arial, sans-serif; font-size: 9.5pt; line-height: 1.45; color: #14283c; margin: 0; }
            @media screen { body { max-width: 178mm; margin: 0 auto; padding: 8mm; background: #fff; } }
            table { width: 100%%; border-collapse: collapse; }
            td, th { vertical-align: top; text-align: left; }
            .head { border-bottom: 1.5pt solid #17406b; }
            .head td { padding-bottom: 8pt; }
            .head .clinic { text-align: right; font-size: 8.5pt; color: #3c4d5e; }
            .head .clinic b { font-size: 10.5pt; color: #17406b; }
            h1 { font-size: 14pt; color: #17406b; margin: 12pt 0 6pt; }
            h2 { font-size: 10pt; color: #17406b; margin: 12pt 0 4pt; page-break-after: avoid; }
            .who td { padding: 3pt 8pt 3pt 0; }
            .label { font-size: 7.5pt; color: #5b6b7a; display: block; }
            .medicine { border: 0.75pt solid #c9d4df; padding: 6pt 8pt; margin-bottom: 5pt; page-break-inside: avoid; }
            .medicine b { font-size: 10.5pt; }
            .medicine .small { font-size: 8pt; color: #3c4d5e; }
            .medicine td { padding: 2pt 8pt 0 0; font-size: 9pt; }
            ul { margin: 0; padding-left: 14pt; } li { margin-bottom: 2pt; page-break-inside: avoid; }
            .sign { margin-top: 26pt; page-break-inside: avoid; }
            .sign td { width: 50%%; } .line { border-top: 0.75pt solid #14283c; padding-top: 3pt; margin-top: 30pt; width: 62mm; }
            .note { border: 1pt solid #b3541e; color: #8a3d12; padding: 5pt 8pt; margin-top: 8pt; font-size: 8.5pt; }
            """;

    /** Only for the view in the browser: on a phone the columns go below each other. Never in the PDF (always A4). */
    private static final String PHONE_CSS = """
            @media screen and (max-width: 560px) {
              body { padding: 4mm; overflow-wrap: anywhere; }
              .head td, .who td, .sign td { display: block; width: auto; }
              .head .clinic { text-align: left; }
              .medicine td { display: inline-block; min-width: 40%; }
            }
            """;

    private static final byte[] FONT = read("DejaVuSans.ttf");
    private static final byte[] BOLD = read("DejaVuSans-Bold.ttf");
    private static final String LOGO = "data:image/png;base64," + Base64.getEncoder().encodeToString(read("logo.png"));

    private Paper() {
    }

    /** The document up to its title. footer: at the bottom of every printed page. screen: also readable on a phone. */
    public static StringBuilder start(String title, String footer, String heading, String clinic, String address, String phone, boolean screen) {
        StringBuilder b = new StringBuilder("<!DOCTYPE html>\n<html lang=\"en\"><head><meta charset=\"UTF-8\"/><title>")
                .append(esc(title)).append("</title><style>").append(CSS.formatted(footer.replaceAll("[\"\\\\<>&]", "")))
                .append(screen ? PHONE_CSS : "").append("</style></head><body>");
        b.append("<table class=\"head\"><tr><td><img src=\"").append(LOGO).append("\" alt=\"GuestCare\" style=\"width:52mm\"/></td><td class=\"clinic\"><b>")
                .append(esc(clinic)).append("</b>").append(line(address)).append(line(phone)).append("</td></tr></table>");
        return b.append("<h1>").append(esc(heading)).append("</h1>");
    }

    /** The empty signature line and the end of the document. */
    public static String end(StringBuilder b, String doctorName) {
        return b.append("<table class=\"sign\"><tr><td></td><td><div class=\"line\">Doctor's signature<br/>").append(esc(doctorName))
                .append("</div></td></tr></table></body></html>").toString();
    }

    public static byte[] pdf(String html) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PdfRendererBuilder builder = new PdfRendererBuilder();
            builder.useFont(() -> new java.io.ByteArrayInputStream(FONT), "DejaVu Sans", 400,
                    com.openhtmltopdf.outputdevice.helper.BaseRendererBuilder.FontStyle.NORMAL, true);
            builder.useFont(() -> new java.io.ByteArrayInputStream(BOLD), "DejaVu Sans", 700,
                    com.openhtmltopdf.outputdevice.helper.BaseRendererBuilder.FontStyle.NORMAL, true);
            builder.withHtmlContent(html, null);
            builder.toStream(out);
            builder.run();
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("The PDF could not be made.", e);
        }
    }

    public static String day(java.time.LocalDate date) {
        return DAY.format(date);
    }

    public static void list(StringBuilder b, String title, List<String> values) {
        if (values.isEmpty()) return;
        b.append("<h2>").append(esc(title)).append("</h2><ul>");
        values.forEach(v -> b.append("<li>").append(esc(v)).append("</li>"));
        b.append("</ul>");
    }

    public static String cell(String label, String value) {
        return "<td><span class=\"label\">" + esc(label) + "</span>" + (blank(value) ? "–" : esc(value)) + "</td>";
    }

    private static String line(String s) {
        return blank(s) ? "" : "<br/>" + esc(s);
    }

    public static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    /** Escaped for XHTML; control characters (not allowed in XML) are left out. */
    public static String esc(String s) {
        if (s == null) return "";
        return s.replaceAll("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F]", "").replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;");
    }

    private static byte[] read(String name) {
        try (InputStream in = Paper.class.getResourceAsStream("/prescription/" + name)) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
