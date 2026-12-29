package com.resortclinic.backend.encounter;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.resortclinic.backend.encounter.EncounterDtos.CreateRequest;
import com.resortclinic.backend.encounter.EncounterDtos.EncounterDto;
import com.resortclinic.backend.encounter.EncounterDtos.PrescriptionDto;
import com.resortclinic.backend.encounter.EncounterDtos.PrescriptionRequest;
import com.resortclinic.backend.encounter.EncounterDtos.VitalSignsDto;
import com.resortclinic.backend.dss.ClinicalDecisionService;
import com.resortclinic.backend.dss.DssAlertLog;
import com.resortclinic.backend.dss.DssDtos;
import com.resortclinic.backend.dss.DssEvaluation;
import com.resortclinic.backend.dss.MedicationSafetyService;
import com.resortclinic.backend.followup.FollowUp;
import com.resortclinic.backend.followup.FollowUpService;
import com.resortclinic.backend.medication.MedicationService;
import com.resortclinic.backend.patient.Patient;
import com.resortclinic.backend.patient.PatientService;

import tools.jackson.databind.ObjectMapper;

/**
 * Saves an encounter and everything linked to it, in ONE transaction (all or nothing):
 *  - vital signs
 *  - prescriptions -> stock is taken out (MedicationService.dispense, FEFO)      [Salma's module]
 *  - "Follow-up: Yes" -> one entry in the shared follow-up list                   [Ahmed's module]
 *  - opened with "Start visit" -> that follow-up becomes COMPLETED                [Ahmed's module]
 * If anything fails (not enough stock, slot already booked …) nothing is saved.
 */
@Service
public class EncounterService {

    private final EncounterRepository encounters;
    private final ClassificationRepository classifications;
    private final PatientService patients;
    private final MedicationService medications;
    private final FollowUpService followUps;
    private final ClinicalDecisionService clinicalDss;
    private final MedicationSafetyService medicationDss;
    private final DssAlertLog dssLog;
    private final NurseVitalSignsRepository nurseVitals;
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    public EncounterService(EncounterRepository encounters, ClassificationRepository classifications,
                            PatientService patients, MedicationService medications, FollowUpService followUps,
                            ClinicalDecisionService clinicalDss, MedicationSafetyService medicationDss, DssAlertLog dssLog,
                            NurseVitalSignsRepository nurseVitals, JdbcTemplate jdbc, ObjectMapper json) {
        this.encounters = encounters;
        this.classifications = classifications;
        this.patients = patients;
        this.medications = medications;
        this.followUps = followUps;
        this.clinicalDss = clinicalDss;
        this.medicationDss = medicationDss;
        this.dssLog = dssLog;
        this.nurseVitals = nurseVitals;
        this.jdbc = jdbc;
        this.json = json;
    }

    @Transactional
    public EncounterDto create(CreateRequest r, Long doctorId) {
        Patient patient = patients.get(r.patientId());
        Classification classification = classification(r);

        rejectDoubleSubmit(r);
        NurseVitalSigns fromNurse = nurseRecording(r, patient.getId());
        validate(r);
        // decision support on the visit as it is sent, BEFORE anything is saved or taken from stock
        Checked checked = decisionSupport(patient.getId(), r, null);
        List<DssEvaluation.DssAlert> shown = checked.alerts();
        Map<String, String> acknowledged = acknowledgements(r);
        requireReview(shown, acknowledged);

        Texts t = texts(r);
        Encounter encounter = new Encounter(patient.getId(), doctorId, classification, t.complaint(),
                r.history(), r.examination(), t.diagnosis(), t.status(), t.treatment(), t.instructions(), r.notes());
        addItems(encounter, r);

        encounter.setPregnancy(r.pregnancyStatus(), r.gestationWeeks());
        encounter.setSubmissionId(r.submissionId() == null || r.submissionId().isBlank() ? null : r.submissionId());
        if (r.vitalSigns() != null) {
            VitalSigns vitals = new VitalSigns(encounter);
            vitals.update(r.vitalSigns());
            encounter.setVitalSigns(vitals);
        }
        for (PrescriptionRequest line : lines(r)) {
            encounter.addPrescription(new Prescription(encounter, line));
        }
        encounter = encounters.saveAndFlush(encounter);   // prescriptions get their ids here
        settleStock(encounter, doctorId);
        saveDecisions(encounter, r, doctorId);

        Long plannedFollowUpId = null;
        if (r.followUp() != null) {
            FollowUp planned = followUps.createFromEncounter(patient.getId(), encounter.getId(),
                    r.followUp().date(), r.followUp().time(), r.followUp().reason());
            plannedFollowUpId = planned.getId();
        }

        if (r.fromFollowUpId() != null) {
            followUps.completeWithEncounter(r.fromFollowUpId(), encounter.getId());
            encounter.linkFollowUp(r.fromFollowUpId());
        }

        dssLog.record(patient.getId(), encounter.getId(), shown, acknowledged, doctorId);
        if (fromNurse != null) {
            fromNurse.confirm(encounter.getId(), doctorId, java.time.LocalDateTime.now()); // reviewed by the doctor in this visit
            nurseVitals.saveAndFlush(fromNurse);
        }
        encounter = encounters.saveAndFlush(encounter);
        return toDto(encounter, plannedFollowUpId, checked.warnings());
    }

    /**
     * The doctor corrects a saved visit. The version before is kept (encounter_history), a removed medicine keeps its line,
     * and the stock is settled by the difference only. Warnings already acknowledged for this visit are not asked again.
     */
    @Transactional
    public EncounterDto update(Long id, CreateRequest r, Long doctorId) {
        Encounter encounter = get(id);
        if (!encounter.getPatientId().equals(r.patientId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A saved visit cannot be moved to another patient.");
        }
        if (r.revision() == null || r.revision() != encounter.getRevision()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This visit was changed in the meantime. Open it again before correcting it.");
        }
        Classification classification = classification(r);
        validate(r);
        Checked checked = decisionSupport(encounter.getPatientId(), r, id);
        List<DssAlertLog.Acknowledged> before = dssLog.acknowledgedFor(id);
        List<DssEvaluation.DssAlert> open = checked.alerts().stream().filter(a -> !DssAlertLog.isAcknowledged(before, a)).toList();
        Map<String, String> acknowledged = acknowledgements(r);
        requireReview(open, acknowledged);

        jdbc.update("INSERT INTO encounter_history (encounter_id, revision, snapshot, changed_by) VALUES (?, ?, ?, ?)", id,
                encounter.getRevision(), json.writeValueAsString(toDto(encounter, null, List.of())), doctorId);
        Texts t = texts(r);
        encounter.correct(classification, t.complaint(), r.history(), r.examination(), t.diagnosis(), t.status(), t.treatment(),
                t.instructions(), r.notes(), doctorId);
        encounter.setPregnancy(r.pregnancyStatus(), r.gestationWeeks());
        encounter.getItems().clear();
        addItems(encounter, r);
        if (r.vitalSigns() != null) {
            if (encounter.getVitalSigns() == null) encounter.setVitalSigns(new VitalSigns(encounter));
            encounter.getVitalSigns().update(r.vitalSigns());
        }

        List<Prescription> kept = new ArrayList<>();
        for (PrescriptionRequest line : lines(r)) {
            Prescription saved = line.id() == null ? null : encounter.getPrescriptions().stream()
                    .filter(p -> line.id().equals(p.getId()) && p.isSameMedicine(line) && !kept.contains(p)).findFirst().orElse(null);
            if (saved != null) {
                saved.update(line);
            } else {
                saved = new Prescription(encounter, line);
                encounter.addPrescription(saved);
            }
            kept.add(saved);
        }
        encounter.getPrescriptions().stream().filter(p -> !kept.contains(p)).forEach(Prescription::remove);
        encounter = encounters.saveAndFlush(encounter);
        settleStock(encounter, doctorId);
        saveDecisions(encounter, r, doctorId);

        Long plannedFollowUpId = null;
        if (r.followUp() != null) {
            boolean planned = followUps.forPatient(encounter.getPatientId()).stream()
                    .anyMatch(f -> id.equals(f.getEncounterId()) && f.getSource() == FollowUp.Source.ENCOUNTER
                            && f.getStatus() != FollowUp.Status.CANCELLED);
            if (planned) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "This visit already has a follow-up. Change it on the Follow-Ups page.");
            }
            plannedFollowUpId = followUps.createFromEncounter(encounter.getPatientId(), id, r.followUp().date(),
                    r.followUp().time(), r.followUp().reason()).getId();
        }
        dssLog.record(encounter.getPatientId(), id, open, acknowledged, doctorId);
        return toDto(encounter, plannedFollowUpId, checked.warnings());
    }

    /** The warnings of a saved visit nobody acknowledged yet, and the checks that could not be completed (before issuing). */
    public Checked reviewSaved(Encounter e) {
        List<DssDtos.MedicineInput> medicines = e.getPrescriptions().stream().map(p -> new DssDtos.MedicineInput(null,
                p.getMedicationId(), p.getMedicineName(), p.getActiveIngredients(), p.getRxcui(), p.getRoute())).toList();
        List<DssEvaluation.DssAlert> alerts = new ArrayList<>(clinicalDss.evaluate(new DssDtos.ClinicalRequest(e.getPatientId(),
                e.getVitalSigns() == null ? null : e.getVitalSigns().toDto(), e.getPregnancyStatus(), e.getGestationWeeks(),
                e.getId(), e.getComplaint())).alerts());
        Checked checked = check(e.getPatientId(), medicines, e.getPregnancyStatus(), e.getGestationWeeks(), alerts);
        List<DssAlertLog.Acknowledged> before = dssLog.acknowledgedFor(e.getId());
        return new Checked(checked.alerts().stream().filter(DssEvaluation.DssAlert::needsReview)
                .filter(a -> !DssAlertLog.isAcknowledged(before, a)).toList(), checked.warnings(), checked.incomplete());
    }

    /** Saves what the doctor acknowledged after the visit was saved (the final check before issuing). */
    @Transactional
    public void acknowledge(Encounter e, List<DssEvaluation.DssAlert> open, List<EncounterDtos.AlertAcknowledgement> answers, Long doctorId) {
        Map<String, String> acknowledged = acknowledgements(answers);
        requireReview(open, acknowledged);
        dssLog.record(e.getPatientId(), e.getId(), open, acknowledged, doctorId);
    }

    // ---------- lists and texts ----------

    private record Texts(String complaint, String diagnosis, Encounter.DiagnosisStatus status, String treatment, String instructions) {
    }

    /** The joined texts for reports and statistics. A diagnosis counts as confirmed only when the doctor confirmed one. */
    private static Texts texts(CreateRequest r) {
        List<String> confirmed = confirmed(r);
        String diagnosis = join(confirmed.isEmpty() ? suspected(r) : confirmed, "; ");
        return new Texts(join(complaints(r), ", "), diagnosis == null ? "" : diagnosis, // not required (Dec 29, 2026)
                confirmed.isEmpty() ? Encounter.DiagnosisStatus.PROVISIONAL : Encounter.DiagnosisStatus.CONFIRMED,
                join(list(r.treatments(), r.treatment()), "; "), join(list(r.furtherInstructions(), r.instructions()), "; "));
    }

    private static List<String> complaints(CreateRequest r) {
        return list(r.mainComplaints(), r.complaint());
    }

    private static List<String> confirmed(CreateRequest r) {
        if (r.diagnoses() != null || r.suspectedDiagnoses() != null) return list(r.diagnoses(), null);
        return r.diagnosisStatus() == Encounter.DiagnosisStatus.CONFIRMED ? list(null, r.diagnosis()) : List.of();
    }

    private static List<String> suspected(CreateRequest r) {
        if (r.diagnoses() != null || r.suspectedDiagnoses() != null) return list(r.suspectedDiagnoses(), null);
        return r.diagnosisStatus() == Encounter.DiagnosisStatus.CONFIRMED ? List.of() : list(null, r.diagnosis());
    }

    /** Trimmed, without empty entries and without the same entry twice (upper/lower case and spaces do not matter). */
    private static List<String> list(List<String> values, String text) {
        List<String> all = values != null ? values : text == null ? List.of() : List.of(text);
        Map<String, String> unique = new java.util.LinkedHashMap<>();
        all.stream().filter(v -> v != null && !v.isBlank()).map(v -> v.trim().replaceAll("\\s+", " "))
                .forEach(v -> unique.putIfAbsent(v.toLowerCase(java.util.Locale.ROOT), v));
        return List.copyOf(unique.values());
    }

    private static String join(List<String> values, String separator) {
        return values.isEmpty() ? null : String.join(separator, values);
    }

    private static void addItems(Encounter e, CreateRequest r) {
        addAll(e, EncounterItem.Kind.MAIN_COMPLAINT, complaints(r));
        addAll(e, EncounterItem.Kind.DIAGNOSIS, confirmed(r));
        addAll(e, EncounterItem.Kind.SUSPECTED_DIAGNOSIS, suspected(r));
        addAll(e, EncounterItem.Kind.TREATMENT, list(r.treatments(), r.treatment()));
        addAll(e, EncounterItem.Kind.INSTRUCTION, list(r.furtherInstructions(), r.instructions()));
        if (r.investigations() != null) {
            Set<String> seen = new java.util.HashSet<>();
            r.investigations().stream().filter(i -> seen.add(i.category() + i.label().trim().toLowerCase(java.util.Locale.ROOT)))
                    .forEach(i -> e.addItem(EncounterItem.Kind.INVESTIGATION, i.label().trim(), i.category()));
        }
    }

    private static void addAll(Encounter e, EncounterItem.Kind kind, List<String> labels) {
        labels.forEach(l -> e.addItem(kind, l.length() > 300 ? l.substring(0, 300) : l, null));
    }

    private static List<PrescriptionRequest> lines(CreateRequest r) {
        return r.prescriptions() == null ? List.of() : r.prescriptions();
    }

    private Classification classification(CreateRequest r) {
        String name = r.classification() == null || r.classification().isBlank() ? "Other" : r.classification().trim();
        return classifications.findByNameIgnoreCase(name)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown classification: " + name));
    }

    private static void validate(CreateRequest r) {
        if (complaints(r).isEmpty()) throw bad("Enter at least one main complaint.");
        Texts t = texts(r);
        if (t.complaint().length() > 2000 || t.diagnosis().length() > 2000) throw bad("The complaints or diagnoses are too long.");
        for (List<String> texts : List.of(list(r.treatments(), r.treatment()), list(r.furtherInstructions(), r.instructions()))) {
            if (String.join("; ", texts).length() > 4000) throw bad("The treatment or the instructions are too long.");
        }
        for (PrescriptionRequest line : lines(r)) {
            if (line.medicationId() == null) {
                if (line.name() == null || line.name().isBlank()) throw bad("Enter the name of every prescribed medicine.");
                if (Boolean.TRUE.equals(line.dispensed())) throw bad(line.name() + " is not in the clinic's stock, so the clinic cannot dispense it.");
            } else if (!Boolean.FALSE.equals(line.dispensed()) && line.quantity() == null) {
                throw bad("Enter the quantity of every medicine the clinic dispenses.");
            }
        }
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    /** Returned units first, so a corrected line can use them. */
    private void settleStock(Encounter e, Long doctorId) {
        e.getAllPrescriptions().stream().filter(p -> p.getMedicationId() != null)
                .sorted(java.util.Comparator.comparingInt(Prescription::unitsToDispense))
                .forEach(p -> medications.settle(p.getMedicationId(), p.getId(), p.unitsToDispense(), doctorId, LocalDate.now()));
    }

    private void saveDecisions(Encounter e, CreateRequest r, Long doctorId) {
        if (r.suggestionDecisions() == null) return;
        r.suggestionDecisions().forEach(d -> jdbc.update("""
                INSERT INTO dss_suggestion_decisions (patient_id, encounter_id, rule_code, rule_version, kind, suggestion,
                                                      decision, final_label, reason, user_id)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""", e.getPatientId(), e.getId(), d.ruleCode(), d.ruleVersion(), d.kind(),
                d.suggestion(), d.decision(), d.finalLabel(), d.reason(), doctorId));
    }

    /** The nurse's measurement this visit was based on: same patient, not yet used by another visit. */
    private NurseVitalSigns nurseRecording(CreateRequest r, Long patientId) {
        if (r.nurseVitalSignsId() == null) return null;
        NurseVitalSigns v = nurseVitals.findById(r.nurseVitalSignsId()).filter(x -> x.getPatientId().equals(patientId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "The nurse's vital signs belong to another patient."));
        if (v.isConfirmed()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "These vital signs were already confirmed in another visit.");
        }
        return v;
    }

    /** The same visit form sent twice (double click, network retry): the second request saves nothing, takes no stock. */
    private void rejectDoubleSubmit(CreateRequest r) {
        if (r.submissionId() != null && !r.submissionId().isBlank() && encounters.existsBySubmissionId(r.submissionId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This visit was already saved – it was not saved again.");
        }
    }

    /** alerts of the visit; warnings as short sentences; incomplete: medicines whose check could not be completed. */
    public record Checked(List<DssEvaluation.DssAlert> alerts, List<String> warnings, List<String> incomplete) {
    }

    /** What the decision support shows for this visit: clinical rules and the prescription lines. */
    private Checked decisionSupport(Long patientId, CreateRequest r, Long encounterId) {
        List<DssEvaluation.DssAlert> shown = new ArrayList<>(clinicalDss.evaluate(new DssDtos.ClinicalRequest(patientId,
                r.vitalSigns(), r.pregnancyStatus(), r.gestationWeeks(), encounterId, join(complaints(r), ", "))).alerts());
        List<DssDtos.MedicineInput> medicines = lines(r).stream().map(p -> new DssDtos.MedicineInput(null, p.medicationId(),
                p.name(), p.activeIngredient(), p.rxcui(), p.route())).toList();
        return check(patientId, medicines, r.pregnancyStatus(), r.gestationWeeks(), shown);
    }

    private Checked check(Long patientId, List<DssDtos.MedicineInput> medicines, Encounter.PregnancyStatus pregnancy,
                          Integer weeks, List<DssEvaluation.DssAlert> shown) {
        Set<String> warnings = new LinkedHashSet<>();
        Set<String> incomplete = new LinkedHashSet<>();
        if (!medicines.isEmpty()) {
            for (DssDtos.MedicationLine line : medicationDss.evaluate(new DssDtos.MedicationRequest(patientId, null, pregnancy, weeks, medicines)).lines()) {
                shown.addAll(line.alerts());
                line.alerts().stream().filter(a -> "CRITICAL".equals(a.severity())).forEach(a -> warnings.add(a.message()));
                if (line.safetyNotice() != null) {
                    incomplete.add(line.medicationName() + ": " + line.safetyNotice() + " (" + String.join("; ", line.incomplete()) + ")");
                }
            }
        }
        warnings.addAll(incomplete);
        return new Checked(shown, List.copyOf(warnings), List.copyOf(incomplete));
    }

    /** "ruleCode|subject" -> the doctor's reason (may be empty). */
    private static Map<String, String> acknowledgements(CreateRequest r) {
        return acknowledgements(r.acknowledgedAlerts());
    }

    private static Map<String, String> acknowledgements(List<EncounterDtos.AlertAcknowledgement> answers) {
        Map<String, String> acknowledged = new HashMap<>();
        if (answers != null) {
            answers.forEach(a -> acknowledged.put(a.ruleCode() + "|" + (a.subject() == null ? "" : a.subject()),
                    a.reason() == null ? "" : a.reason()));
        }
        return acknowledged;
    }

    /**
     * Every warning the decision support shows (WARNING and above, not an "already alerted" repeat) must be acknowledged by
     * the doctor before the visit is saved; a CRITICAL one also needs a reason. The doctor may always override – the DSS
     * supports clinical judgement – but not silently. Saved in dss_alert_log (rule, reason, doctor, visit, time).
     */
    static void requireReview(List<DssEvaluation.DssAlert> shown, Map<String, String> acknowledged) {
        Set<String> open = new LinkedHashSet<>();
        for (DssEvaluation.DssAlert a : shown) {
            if (!a.needsReview()) continue;
            String key = a.ruleCode() + "|" + (a.subject() == null ? "" : a.subject());
            // an allergy conflict is acknowledged for the medicine it is about, never for all medicines at once
            String general = MedicationSafetyService.ALLERGY.equals(a.ruleCode()) ? key : a.ruleCode() + "|";
            if (!acknowledged.containsKey(key) && !acknowledged.containsKey(general)) {
                open.add(a.ruleCode() + " " + a.title());
            } else if ("CRITICAL".equals(a.severity())
                    && acknowledged.getOrDefault(key, acknowledged.getOrDefault(general, "")).isBlank()) {
                open.add(a.ruleCode() + " " + a.title() + " (reason required)");
            }
        }
        if (!open.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Decision support: review and acknowledge before saving – " + String.join("; ", open));
        }
    }

    @Transactional
    public EncounterDto updateVitalSigns(Long encounterId, VitalSignsDto dto) {
        Encounter encounter = get(encounterId);
        VitalSigns vitals = encounter.getVitalSigns();
        if (vitals == null) {
            vitals = new VitalSigns(encounter);
            encounter.setVitalSigns(vitals);
        }
        vitals.update(dto);
        return toDto(encounters.saveAndFlush(encounter), null, List.of());
    }

    @Transactional(readOnly = true)
    public Encounter get(Long id) {
        return encounters.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Encounter " + id + " not found."));
    }

    @Transactional(readOnly = true)
    public EncounterDto getDto(Long id) {
        return toDto(get(id), null, List.of());
    }

    @Transactional(readOnly = true)
    public List<EncounterDto> forPatient(Long patientId) {
        patients.get(patientId);
        return encounters.findByPatientIdOrderByVisitDateTimeDesc(patientId).stream()
                .map(e -> toDto(e, null, List.of())).toList();
    }

    @Transactional(readOnly = true)
    public List<EncounterDto> onDay(LocalDate day) {
        return between(day, day);
    }

    /** All visits from the first to the last day (both included), newest first. */
    @Transactional(readOnly = true)
    public List<EncounterDto> between(LocalDate first, LocalDate last) {
        return encounters.findByVisitDateTimeBetweenOrderByVisitDateTimeDesc(first.atStartOfDay(),
                        last.plusDays(1).atStartOfDay()).stream()
                .map(e -> toDto(e, null, List.of())).toList();
    }

    @Transactional(readOnly = true)
    public List<String> classificationNames() {
        return classifications.findByActiveTrueOrderByIdAsc().stream().map(Classification::getName).toList();
    }

    private EncounterDto toDto(Encounter e, Long plannedFollowUpId, List<String> warnings) {
        Map<Long, String> medNames = e.getPrescriptions().stream()
                .map(Prescription::getMedicationId).filter(java.util.Objects::nonNull).distinct()
                .collect(Collectors.toMap(Function.identity(), id -> medications.get(id).getName()));
        List<PrescriptionDto> prescriptions = e.getPrescriptions().stream()
                .map(p -> new PrescriptionDto(p.getId(), p.getMedicationId(),
                        p.getMedicationId() == null ? p.getMedicineName() : medNames.get(p.getMedicationId()), p.getQuantity(),
                        p.getDose(), p.getFrequency(), p.getDurationDays(), p.getSource().name(), p.isDispensed(),
                        p.getActiveIngredients(), p.getStrength(), p.getRoute(), p.getInstructions(), p.getRxcui()))
                .toList();
        VitalSigns v = e.getVitalSigns();
        return new EncounterDto(e.getId(), e.getPatientId(), e.getDoctorId(), e.getVisitDateTime(),
                e.getClassification().getName(), e.getComplaint(), e.getHistory(), e.getExamination(),
                e.getDiagnosis(), e.getDiagnosisStatus().name(), e.getTreatment(), e.getInstructions(),
                e.getNotes(), v == null ? null : v.toDto(), v == null ? List.of() : v.warnings(),
                prescriptions, e.getFollowUpId(), plannedFollowUpId, warnings,
                e.getPregnancyStatus() == null ? null : e.getPregnancyStatus().name(), e.getGestationWeeks(),
                e.labels(EncounterItem.Kind.MAIN_COMPLAINT), e.labels(EncounterItem.Kind.DIAGNOSIS),
                e.labels(EncounterItem.Kind.SUSPECTED_DIAGNOSIS), e.labels(EncounterItem.Kind.TREATMENT),
                e.labels(EncounterItem.Kind.INSTRUCTION), e.getItems().stream()
                        .filter(i -> i.getKind() == EncounterItem.Kind.INVESTIGATION)
                        .map(i -> new EncounterDtos.InvestigationRequest(i.getLabel(), i.getCategory())).toList(),
                e.getRevision(), e.getUpdatedAt());
    }
}
