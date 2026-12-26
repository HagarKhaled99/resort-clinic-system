package com.resortclinic.backend.prescription;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.resortclinic.backend.dss.DssEvaluation.DssAlert;
import com.resortclinic.backend.encounter.Encounter;
import com.resortclinic.backend.encounter.EncounterDtos.AlertAcknowledgement;
import com.resortclinic.backend.encounter.EncounterItem;
import com.resortclinic.backend.encounter.EncounterService;
import com.resortclinic.backend.encounter.EncounterService.Checked;
import com.resortclinic.backend.encounter.Prescription;
import com.resortclinic.backend.followup.FollowUp;
import com.resortclinic.backend.followup.FollowUpService;
import com.resortclinic.backend.medication.MedicationService;
import com.resortclinic.backend.patient.PatientService;

import tools.jackson.databind.ObjectMapper;

/**
 * Issued prescriptions (table issued_prescriptions, Flyway V41).
 *  - Saving a visit publishes nothing. The doctor issues a document after a last safety check, and sends it to the patient's
 *    portal as a separate step.
 *  - An issued document never changes. When the visit was corrected, a new revision is issued (with the reason) and the old
 *    one is marked SUPERSEDED; both stay readable.
 *  - Issuing or sending again makes no second copy. Nothing here touches the stock.
 */
@Service
public class IssuedPrescriptionService {

    private static final Map<EncounterItem.Category, String> TYPES = new LinkedHashMap<>(Map.of(
            EncounterItem.Category.LAB_BLOOD, "Blood tests", EncounterItem.Category.LAB_URINE, "Urine tests",
            EncounterItem.Category.LAB_OTHER, "Other laboratory tests", EncounterItem.Category.XRAY, "X-ray",
            EncounterItem.Category.ULTRASOUND, "Ultrasound", EncounterItem.Category.CT, "CT", EncounterItem.Category.MRI, "MRI",
            EncounterItem.Category.OTHER, "Other imaging and tests"));

    public record Issued(Long id, String number, Long encounterId, Long patientId, int revision, int visitRevision, String status,
                         String doctorName, String revisionReason, LocalDateTime issuedAt, LocalDateTime sentAt,
                         LocalDateTime lastSentAt, int timesSent, LocalDateTime viewedAt) {
    }

    /** openAlerts must be acknowledged; incomplete checks must be confirmed; problems block issuing. */
    public record Preview(String html, int visitRevision, List<DssAlert> openAlerts, List<String> incomplete,
                          List<String> problems, List<Issued> issued) {
    }

    /** What the patient sees in the list: no visit number, no safety information. */
    public record PatientPrescription(Long id, String number, int revision, boolean replaced, String doctorName,
                                      LocalDateTime issuedAt, LocalDateTime receivedAt, boolean isNew) {
    }

    private record Row(Issued issued, String content) {
    }

    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final EncounterService encounters;
    private final PatientService patients;
    private final MedicationService medications;
    private final FollowUpService followUps;
    private final DoctorProfileService profiles;
    private final PrescriptionDocument document;

    public IssuedPrescriptionService(JdbcTemplate jdbc, ObjectMapper json, EncounterService encounters, PatientService patients,
                                     MedicationService medications, FollowUpService followUps, DoctorProfileService profiles,
                                     PrescriptionDocument document) {
        this.jdbc = jdbc;
        this.json = json;
        this.encounters = encounters;
        this.patients = patients;
        this.medications = medications;
        this.followUps = followUps;
        this.profiles = profiles;
        this.document = document;
    }

    @Transactional(readOnly = true)
    public Preview preview(Long encounterId, Long doctorId) {
        Encounter e = encounters.get(encounterId);
        PrescriptionContent content = content(e, doctorId);
        List<Issued> issued = forEncounter(encounterId);
        Checked review = encounters.reviewSaved(e);
        int next = issued.isEmpty() ? 1 : issued.get(0).revision() + 1;
        return new Preview(document.html(content, new PrescriptionDocument.Head(number(e), next,
                PrescriptionDocument.day(LocalDate.now()), "PREVIEW")), e.getRevision(), review.alerts(), review.incomplete(),
                problems(content), issued);
    }

    private static List<String> problems(PrescriptionContent c) {
        List<String> problems = new ArrayList<>();
        if (c.isEmpty()) problems.add("The visit has no medicine, request, treatment or instruction to print.");
        return problems;
    }

    /**
     * The doctor confirms the preview. visitRevision: the version of the visit that was previewed. Issuing the same version
     * again returns the document that exists.
     */
    @Transactional
    public Issued issue(Long encounterId, Integer visitRevision, boolean confirmed, List<AlertAcknowledgement> answers,
                        String reason, Long doctorId) {
        // one issue at a time per visit: the second click waits here and then finds the document of the first
        jdbc.queryForList("SELECT id FROM encounters WHERE id = ? FOR UPDATE", encounterId);
        Encounter e = encounters.get(encounterId);
        if (visitRevision == null || visitRevision != e.getRevision()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The visit was changed after this preview. Check the new preview first.");
        }
        PrescriptionContent content = content(e, doctorId);
        String contentJson = json.writeValueAsString(content);
        List<Issued> before = forEncounter(encounterId);
        Issued current = before.stream().filter(i -> i.status().equals("FINAL")).findFirst().orElse(null);
        if (current != null && json.readTree(contentJson).equals(json.readTree(row(current.id()).content()))) return current;

        problems(content).forEach(p -> {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, p);
        });
        Checked review = encounters.reviewSaved(e);
        encounters.acknowledge(e, review.alerts(), answers, doctorId);   // 409 while a warning is open
        if (!confirmed) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, review.incomplete().isEmpty()
                    ? "Confirm that you reviewed the prescription." : String.join(" ", review.incomplete()));
        }
        if (current != null && (reason == null || reason.isBlank())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Give the reason for the new version of the prescription.");
        }
        int revision = before.isEmpty() ? 1 : before.get(0).revision() + 1;
        if (current != null) jdbc.update("UPDATE issued_prescriptions SET status = 'SUPERSEDED' WHERE encounter_id = ? AND status = 'FINAL'", encounterId);
        String safety = json.writeValueAsString(Map.of("acknowledged", review.alerts().stream().map(a -> a.ruleCode() + " " + a.message()).toList(),
                "incomplete", review.incomplete()));
        jdbc.update("""
                INSERT INTO issued_prescriptions (document_number, encounter_id, patient_id, doctor_id, revision, visit_revision,
                                                  content, safety_review, revision_reason)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)""", number(e), encounterId, e.getPatientId(), doctorId, revision, e.getRevision(),
                contentJson, safety, current == null ? null : reason.trim());
        return forEncounter(encounterId).get(0);
    }

    /** Makes the document visible in the patient's portal. Sending again only counts and marks it as new again. */
    @Transactional
    public Issued send(Long id, Long doctorId) {
        Issued issued = get(id);
        if (!issued.status().equals("FINAL")) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This version was replaced. Send the newest version.");
        }
        jdbc.update("""
                UPDATE issued_prescriptions SET sent_at = COALESCE(sent_at, CURRENT_TIMESTAMP), sent_by = COALESCE(sent_by, ?),
                       last_sent_at = CURRENT_TIMESTAMP, times_sent = times_sent + 1, viewed_at = NULL WHERE id = ?""", doctorId, id);
        return get(id);
    }

    @Transactional(readOnly = true)
    public Issued get(Long id) {
        return row(id).issued();
    }

    @Transactional(readOnly = true)
    public List<Issued> forEncounter(Long encounterId) {
        return jdbc.query(SELECT + " WHERE i.encounter_id = ? ORDER BY i.revision DESC", (rs, n) -> map(rs), encounterId);
    }

    @Transactional(readOnly = true)
    public List<Issued> forPatient(Long patientId) {
        patients.get(patientId);
        return jdbc.query(SELECT + " WHERE i.patient_id = ? ORDER BY i.issued_at DESC, i.id DESC", (rs, n) -> map(rs), patientId);
    }

    public String html(Long id) {
        Row r = row(id);
        return document.html(json.readValue(r.content(), PrescriptionContent.class), head(r.issued()));
    }

    public byte[] pdf(Long id) {
        Row r = row(id);
        return document.pdf(json.readValue(r.content(), PrescriptionContent.class), head(r.issued()));
    }

    // ---------- patient portal: only what was sent, only the person's own ----------

    @Transactional(readOnly = true)
    public List<PatientPrescription> sentTo(Long patientId) {
        return forPatient(patientId).stream().filter(i -> i.sentAt() != null).map(i -> new PatientPrescription(i.id(), i.number(),
                i.revision(), !i.status().equals("FINAL"), i.doctorName(), i.issuedAt(), i.lastSentAt(),
                i.viewedAt() == null && i.status().equals("FINAL"))).toList();
    }

    /** 404 for anything that is not this person's or was not sent – without saying which. */
    @Transactional
    public void requireSentTo(Long id, Long patientId) {
        int found = jdbc.update("UPDATE issued_prescriptions SET viewed_at = COALESCE(viewed_at, CURRENT_TIMESTAMP) "
                + "WHERE id = ? AND patient_id = ? AND sent_at IS NOT NULL", id, patientId);
        if (found == 0) throw notFound();
    }

    // ---------- content ----------

    private PrescriptionContent content(Encounter e, Long doctorId) {
        DoctorProfileService.Profile p = profiles.get(doctorId);
        List<PrescriptionContent.Medicine> medicines = e.getPrescriptions().stream().map(this::medicine).toList();
        List<PrescriptionContent.Request> requests = e.getItems().stream().filter(i -> i.getKind() == EncounterItem.Kind.INVESTIGATION)
                .sorted(java.util.Comparator.comparing(EncounterItem::getCategory))
                .map(i -> new PrescriptionContent.Request(TYPES.get(i.getCategory()), i.getLabel())).toList();
        String followUp = followUps.forPatient(e.getPatientId()).stream()
                .filter(f -> e.getId().equals(f.getEncounterId()) && f.getSource() == FollowUp.Source.ENCOUNTER).findFirst()
                .map(f -> PrescriptionDocument.day(f.getDate()) + (f.getTime() == null ? "" : ", " + f.getTime())
                        + (f.getReason() == null ? "" : " – " + f.getReason())).orElse(null);
        return new PrescriptionContent(p.clinicName(), p.clinicAddress(), p.clinicPhone(), p.doctorName(), p.professionalTitle(),
                p.registrationNumber(), patients.get(e.getPatientId()).getFullName(), e.getVisitDateTime().toLocalDate(),
                e.labels(EncounterItem.Kind.DIAGNOSIS), medicines, requests, e.labels(EncounterItem.Kind.TREATMENT),
                e.labels(EncounterItem.Kind.INSTRUCTION), followUp);
    }

    private PrescriptionContent.Medicine medicine(Prescription p) {
        String name = p.getMedicationId() == null ? p.getMedicineName() : medications.get(p.getMedicationId()).getName();
        String days = p.getDurationDays() == null ? null : p.getDurationDays() + (p.getDurationDays() == 1 ? " day" : " days");
        return new PrescriptionContent.Medicine(name, p.getActiveIngredients(), p.getStrength(), p.getDose(), p.getFrequency(), days,
                p.getRoute(), p.getQuantity(), p.getInstructions(), p.isDispensed());
    }

    private static String number(Encounter e) {
        return "RX-" + e.getVisitDateTime().getYear() + "-" + String.format("%05d", e.getId());
    }

    private static PrescriptionDocument.Head head(Issued i) {
        return new PrescriptionDocument.Head(i.number(), i.revision(), PrescriptionDocument.day(i.issuedAt().toLocalDate()), i.status());
    }

    private static final String SELECT = "SELECT i.*, u.full_name FROM issued_prescriptions i JOIN users u ON u.id = i.doctor_id";

    private Row row(Long id) {
        return jdbc.query(SELECT + " WHERE i.id = ?", (rs, n) -> new Row(map(rs), rs.getString("content")), id).stream().findFirst()
                .orElseThrow(IssuedPrescriptionService::notFound);
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Prescription not found.");
    }

    private static Issued map(ResultSet rs) throws SQLException {
        return new Issued(rs.getLong("id"), rs.getString("document_number"), rs.getLong("encounter_id"), rs.getLong("patient_id"),
                rs.getInt("revision"), rs.getInt("visit_revision"), rs.getString("status"), rs.getString("full_name"),
                rs.getString("revision_reason"), time(rs, "issued_at"), time(rs, "sent_at"), time(rs, "last_sent_at"),
                rs.getInt("times_sent"), time(rs, "viewed_at"));
    }

    private static LocalDateTime time(ResultSet rs, String column) throws SQLException {
        Timestamp t = rs.getTimestamp(column);
        return t == null ? null : t.toLocalDateTime();
    }
}
