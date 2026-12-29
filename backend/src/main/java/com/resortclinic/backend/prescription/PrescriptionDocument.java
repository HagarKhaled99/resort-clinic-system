package com.resortclinic.backend.prescription;

import java.util.List;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import com.resortclinic.backend.paper.Paper;

import static com.resortclinic.backend.paper.Paper.blank;
import static com.resortclinic.backend.paper.Paper.cell;
import static com.resortclinic.backend.paper.Paper.esc;
import static com.resortclinic.backend.paper.Paper.list;

/**
 * The A4 prescription, up to the medicines (older issued ones keep their other parts): one HTML text for the preview, the patient's view and the PDF, so all three always say the same.
 * Long prescriptions continue on more pages; a medicine is never cut in two. The signature line stays empty for the doctor.
 */
@Component
public class PrescriptionDocument {

    /** state: "PREVIEW" (not issued), "FINAL" or "SUPERSEDED". */
    public record Head(String number, int revision, String issuedOn, String state) {
    }

    public String html(PrescriptionContent c, Head h) {
        return html(c, h, true);
    }

    private String html(PrescriptionContent c, Head h, boolean screen) {
        StringBuilder b = Paper.start("Prescription " + h.number(), "Prescription " + h.number() + " · revision " + h.revision(),
                "Prescription", c.clinicName(), c.clinicAddress(), c.clinicPhone(), screen);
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
        return Paper.end(b, c.doctorName());
    }

    public byte[] pdf(PrescriptionContent c, Head h) {
        return Paper.pdf(html(c, h, false));
    }

    static String day(java.time.LocalDate date) {
        return Paper.day(date);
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
}
