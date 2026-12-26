package com.resortclinic.backend.prescription;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import com.openhtmltopdf.pdfboxout.PdfRendererBuilder;

/**
 * The A4 prescription: one HTML text for the preview, the patient's view and the PDF, so all three always say the same.
 * Long prescriptions continue on more pages; a medicine is never cut in two. The signature line stays empty for the doctor.
 */
@Component
public class PrescriptionDocument {

    /** state: "PREVIEW" (not issued), "FINAL" or "SUPERSEDED". */
    public record Head(String number, int revision, String issuedOn, String state) {
    }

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

    private final byte[] font = read("DejaVuSans.ttf");
    private final byte[] bold = read("DejaVuSans-Bold.ttf");
    private final String logo = "data:image/png;base64," + Base64.getEncoder().encodeToString(read("logo.png"));

    public String html(PrescriptionContent c, Head h) {
        return html(c, h, PHONE_CSS);
    }

    private String html(PrescriptionContent c, Head h, String extraCss) {
        StringBuilder b = new StringBuilder("<!DOCTYPE html>\n<html lang=\"en\"><head><meta charset=\"UTF-8\"/><title>Prescription ")
                .append(esc(h.number())).append("</title><style>")
                .append(CSS.formatted(("Prescription " + h.number() + " · revision " + h.revision()).replaceAll("[\"\\\\<>&]", ""))).append(extraCss)
                .append("</style></head><body>");
        b.append("<table class=\"head\"><tr><td><img src=\"").append(logo).append("\" alt=\"GuestCare\" style=\"width:52mm\"/></td><td class=\"clinic\"><b>")
                .append(esc(c.clinicName())).append("</b>").append(line(c.clinicAddress())).append(line(c.clinicPhone())).append("</td></tr></table>");
        b.append("<h1>Prescription</h1>");
        if ("PREVIEW".equals(h.state())) b.append("<div class=\"note\">Preview – not issued yet.</div>");
        if ("SUPERSEDED".equals(h.state())) b.append("<div class=\"note\">Replaced by a newer version. Do not use this one.</div>");
        b.append("<table class=\"who\"><tr>").append(cell("Patient", c.patientName()))
                .append(cell("Date", h.issuedOn())).append("</tr><tr>")
                .append(cell("Doctor", c.doctorName() + (blank(c.doctorTitle()) ? "" : ", " + c.doctorTitle())
                        + (blank(c.registrationNumber()) ? "" : " (Reg. no. " + c.registrationNumber() + ")")))
                .append(cell("Prescription", h.number() + (h.revision() > 1 ? " · revision " + h.revision() : ""))).append("</tr></table>");
        list(b, "Diagnosis", c.diagnoses());
        if (!c.medicines().isEmpty()) {
            b.append("<h2>Medicines</h2>");
            c.medicines().forEach(m -> medicine(b, m));
        }
        if (!c.requests().isEmpty()) {
            for (var group : c.requests().stream().collect(Collectors.groupingBy(PrescriptionContent.Request::type,
                    java.util.LinkedHashMap::new, Collectors.mapping(PrescriptionContent.Request::label, Collectors.toList()))).entrySet()) {
                list(b, "Requested: " + group.getKey(), group.getValue());
            }
        }
        list(b, "Treatment", c.treatments());
        list(b, "Further Treatment and Instructions", c.instructions());
        if (!blank(c.followUp())) list(b, "Follow-up", List.of(c.followUp()));
        b.append("<table class=\"sign\"><tr><td></td><td><div class=\"line\">Doctor's signature<br/>").append(esc(c.doctorName()))
                .append("</div></td></tr></table></body></html>");
        return b.toString();
    }

    public byte[] pdf(PrescriptionContent c, Head h) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PdfRendererBuilder builder = new PdfRendererBuilder();
            builder.useFont(() -> new java.io.ByteArrayInputStream(font), "DejaVu Sans", 400,
                    com.openhtmltopdf.outputdevice.helper.BaseRendererBuilder.FontStyle.NORMAL, true);
            builder.useFont(() -> new java.io.ByteArrayInputStream(bold), "DejaVu Sans", 700,
                    com.openhtmltopdf.outputdevice.helper.BaseRendererBuilder.FontStyle.NORMAL, true);
            builder.withHtmlContent(html(c, h, ""), null);
            builder.toStream(out);
            builder.run();
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("The PDF could not be made.", e);
        }
    }

    static String day(java.time.LocalDate date) {
        return DAY.format(date);
    }

    private static void medicine(StringBuilder b, PrescriptionContent.Medicine m) {
        b.append("<div class=\"medicine\"><b>").append(esc(m.name())).append("</b>");
        if (!blank(m.strength())) b.append(" ").append(esc(m.strength()));
        if (!blank(m.activeIngredient())) b.append("<div class=\"small\">Active ingredient: ").append(esc(m.activeIngredient())).append("</div>");
        b.append("<table><tr>").append(cell("Dosage", m.dose())).append(cell("Frequency", m.frequency())).append(cell("Duration", m.duration()))
                .append(cell("Route", m.route())).append(cell("Quantity", m.quantity() == null ? null : m.quantity().toString())).append("</tr></table>");
        if (!blank(m.instructions())) b.append("<div>").append(esc(m.instructions())).append("</div>");
        b.append("<div class=\"small\">").append(m.fromClinic() ? "Given by the clinic" : "To be bought in a pharmacy").append("</div></div>");
    }

    private static void list(StringBuilder b, String title, List<String> values) {
        if (values.isEmpty()) return;
        b.append("<h2>").append(esc(title)).append("</h2><ul>");
        values.forEach(v -> b.append("<li>").append(esc(v)).append("</li>"));
        b.append("</ul>");
    }

    private static String cell(String label, String value) {
        return "<td><span class=\"label\">" + esc(label) + "</span>" + (blank(value) ? "–" : esc(value)) + "</td>";
    }

    private static String line(String s) {
        return blank(s) ? "" : "<br/>" + esc(s);
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    /** Escaped for XHTML; control characters (not allowed in XML) are left out. */
    private static String esc(String s) {
        if (s == null) return "";
        return s.replaceAll("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F]", "").replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;");
    }

    private static byte[] read(String name) {
        try (InputStream in = PrescriptionDocument.class.getResourceAsStream("/prescription/" + name)) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
