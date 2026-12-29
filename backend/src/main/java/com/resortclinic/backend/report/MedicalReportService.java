package com.resortclinic.backend.report;

import static com.resortclinic.backend.paper.Paper.blank;
import static com.resortclinic.backend.paper.Paper.cell;
import static com.resortclinic.backend.paper.Paper.day;
import static com.resortclinic.backend.paper.Paper.esc;
import static com.resortclinic.backend.paper.Paper.list;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.resortclinic.backend.encounter.EncounterDtos.EncounterDto;
import com.resortclinic.backend.encounter.EncounterDtos.PrescriptionDto;
import com.resortclinic.backend.encounter.EncounterDtos.VitalSignsDto;
import com.resortclinic.backend.encounter.EncounterItem.Category;
import com.resortclinic.backend.encounter.EncounterService;
import com.resortclinic.backend.paper.Paper;
import com.resortclinic.backend.patient.Patient;
import com.resortclinic.backend.patient.PatientService;
import com.resortclinic.backend.prescription.DoctorProfileService;

/**
 * The medical report of one patient (doctor's feedback, Dec 29, 2026): from the day of arrival to the day of departure, with
 * every visit to the clinic in between. Nothing is stored: it is made from the saved visits each time it is opened, so a new or
 * corrected visit is in it at once. Decision-support warnings, scores and override reasons are not printed.
 * The dates are the ones the patient gave the clinic; the hotel's own stay data is not read.
 */
@Service
public class MedicalReportService {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final Map<Category, String> TYPES = Map.of(Category.LAB_BLOOD, "Blood tests", Category.LAB_URINE, "Urine tests",
            Category.LAB_OTHER, "Other laboratory tests", Category.XRAY, "X-ray", Category.ULTRASOUND, "Ultrasound",
            Category.CT, "CT", Category.MRI, "MRI", Category.OTHER, "Other imaging and tests");

    private final PatientService patients;
    private final EncounterService encounters;
    private final DoctorProfileService profiles;
    private final JdbcTemplate jdbc;

    public MedicalReportService(PatientService patients, EncounterService encounters, DoctorProfileService profiles, JdbcTemplate jdbc) {
        this.patients = patients;
        this.encounters = encounters;
        this.profiles = profiles;
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public String html(Long patientId, Long doctorId) {
        return html(patientId, doctorId, true);
    }

    @Transactional(readOnly = true)
    public byte[] pdf(Long patientId, Long doctorId) {
        return Paper.pdf(html(patientId, doctorId, false));
    }

    private String html(Long patientId, Long doctorId, boolean screen) {
        Patient p = patients.get(patientId);
        DoctorProfileService.Profile doctor = profiles.get(doctorId);
        List<EncounterDto> all = encounters.forPatient(patientId).stream()
                .sorted(Comparator.comparing(EncounterDto::visitDateTime)).toList();
        List<EncounterDto> visits = all.stream().filter(v -> duringStay(v.visitDateTime().toLocalDate(), p)).toList();

        LocalDateTime now = LocalDateTime.now();
        StringBuilder b = Paper.start("Medical report " + p.getFullName(), "Medical report · " + p.getFullName() + " · " + day(now.toLocalDate()),
                "Medical report", doctor.clinicName(), doctor.clinicAddress(), doctor.clinicPhone(), screen);
        person(b, p, now);
        if (visits.isEmpty()) b.append("<p>No visit to the clinic during this stay.</p>");
        for (int i = 0; i < visits.size(); i++) visit(b, visits.get(i), i + 1);
        int outside = all.size() - visits.size();
        if (outside > 0) {
            b.append("<div class=\"note\">").append(outside == 1 ? "1 visit is" : outside + " visits are")
                    .append(" not in this report because the date is before the arrival or after the departure. ")
                    .append("If the dates are wrong, correct them in the patient record.</div>");
        }
        return Paper.end(b, doctor.doctorName() + (blank(doctor.professionalTitle()) ? "" : ", " + doctor.professionalTitle()));
    }

    /** A date the patient did not give does not limit the report: no visit is left out silently. */
    private static boolean duringStay(LocalDate day, Patient p) {
        return (p.getArrivalDate() == null || !day.isBefore(p.getArrivalDate()))
                && (p.getDepartureDate() == null || !day.isAfter(p.getDepartureDate()));
    }

    private static void person(StringBuilder b, Patient p, LocalDateTime now) {
        String room = Stream.of(p.getPlaceOfStay(), blank(p.getRoom()) ? null : "Room " + p.getRoom()).filter(s -> !blank(s)).collect(Collectors.joining(", "));
        String allergies = !blank(p.getAllergies()) ? p.getAllergies()
                : "NO_KNOWN_ALLERGIES".equals(p.getAllergyStatus().name()) ? "No known allergies" : "Not recorded";
        b.append("<table class=\"who\"><tr>").append(cell("Patient", p.getFullName()))
                .append(cell("Date of birth", day(p.getDateOfBirth()) + " (" + p.ageOn(now.toLocalDate()) + " years)"))
                .append(cell("Sex", p.getSex().name().charAt(0) + p.getSex().name().substring(1).toLowerCase())).append("</tr><tr>")
                .append(cell("Nationality", p.getNationality())).append(cell("Passport / ID", p.getPassportNumber())).append(cell("Stay", room))
                .append("</tr><tr>").append(cell("Arrival", p.getArrivalDate() == null ? "Not recorded" : day(p.getArrivalDate())))
                .append(cell("Departure", p.getDepartureDate() == null ? "Not recorded" : day(p.getDepartureDate())))
                .append(cell("Report updated", day(now.toLocalDate()) + ", " + TIME.format(now))).append("</tr><tr>")
                .append(cell("Allergies", allergies)).append(cell("Long-term illnesses", p.getChronicDiseases()))
                .append(cell("Current medicines", p.getCurrentMedicines())).append("</tr></table>");
    }

    private void visit(StringBuilder b, EncounterDto v, int number) {
        String doctor = jdbc.queryForObject("SELECT full_name FROM users WHERE id = ?", String.class, v.doctorId());
        b.append("<h1>Visit ").append(number).append(" – ").append(day(v.visitDateTime().toLocalDate())).append(", ")
                .append(TIME.format(v.visitDateTime())).append("</h1><div>").append(esc(doctor)).append("</div>");
        list(b, "Main complaint", or(v.mainComplaints(), v.complaint()));
        list(b, "History", text(v.history()));
        list(b, "Vital signs", text(vitals(v.vitalSigns())));
        list(b, "Examination", text(v.examination()));
        list(b, "Investigations requested", v.investigations().isEmpty() ? text(note(v, "Investigations: "))
                : v.investigations().stream().map(i -> TYPES.get(i.category()) + ": " + i.label()).toList());
        boolean confirmed = "CONFIRMED".equals(v.diagnosisStatus());
        list(b, "Diagnosis", or(v.diagnoses(), confirmed ? v.diagnosis() : null));
        list(b, "Suspected diagnosis (not confirmed)", or(v.suspectedDiagnoses(), confirmed ? null : v.diagnosis()));
        list(b, "Management", text(note(v, "Management: ")));
        list(b, "Treatment", or(v.treatments(), v.treatment()));
        list(b, "Medicines", v.prescriptions().stream().map(MedicalReportService::medicine).toList());
        list(b, "Instructions", or(v.furtherInstructions(), v.instructions()));
    }

    private static String medicine(PrescriptionDto m) {
        String days = m.durationDays() == null ? null : m.durationDays() + (m.durationDays() == 1 ? " day" : " days");
        String name = m.medicationName() + (blank(m.strength()) ? "" : " " + m.strength());
        return Stream.of(name, m.dose(), m.frequency(), days, m.route()).filter(s -> !blank(s)).collect(Collectors.joining(", "));
    }

    private static String vitals(VitalSignsDto v) {
        if (v == null) return null;
        List<String> parts = new ArrayList<>();
        if (v.systolic() != null || v.diastolic() != null) {
            parts.add("Blood pressure " + (v.systolic() == null ? "?" : v.systolic()) + "/" + (v.diastolic() == null ? "?" : v.diastolic()) + " mmHg");
        }
        if (v.pulse() != null) parts.add("Pulse " + v.pulse() + "/min");
        if (v.temperature() != null) parts.add("Temperature " + v.temperature() + " °C");
        if (v.respiratoryRate() != null) parts.add("Breathing " + v.respiratoryRate() + "/min");
        if (v.spo2() != null) parts.add("Oxygen saturation " + v.spo2() + "%" + (Boolean.TRUE.equals(v.onOxygen()) ? " on oxygen" : ""));
        if (v.weight() != null) parts.add("Weight " + v.weight() + " kg");
        return String.join(", ", parts);
    }

    /** The management (and, in old visits, the investigations) is a line of the notes; other notes are not printed. */
    private static String note(EncounterDto v, String prefix) {
        return v.notes() == null ? null : v.notes().lines().filter(l -> l.startsWith(prefix)).findFirst()
                .map(l -> l.substring(prefix.length())).orElse(null);
    }

    /** Visits from before the lists (V40) only have the text. */
    private static List<String> or(List<String> values, String text) {
        return values == null || values.isEmpty() ? text(text) : values;
    }

    private static List<String> text(String text) {
        return blank(text) ? List.of() : List.of(text);
    }
}
