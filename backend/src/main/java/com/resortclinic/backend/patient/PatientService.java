package com.resortclinic.backend.patient;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;


@Service
public class PatientService {

    private final PatientRepository patients;
    private final JdbcTemplate jdbc;

    public PatientService(PatientRepository patients, JdbcTemplate jdbc) {
        this.patients = patients;
        this.jdbc = jdbc;
    }

    // ---------- added by mistake (V53) ----------

    /** What belongs to a real patient: a record with one of these is not a mistake and stays in the list. */
    private static final Map<String, String> IN_USE = new LinkedHashMap<>();
    static {
        IN_USE.put("SELECT COUNT(*) FROM encounters WHERE patient_id = ?", "a visit");
        IN_USE.put("SELECT COUNT(*) FROM nurse_vital_signs WHERE patient_id = ?", "vital signs measured by the nurse");
        IN_USE.put("SELECT COUNT(*) FROM emergency_alerts WHERE reporter_patient_id = ?", "an emergency report");
        IN_USE.put("SELECT COUNT(*) FROM follow_ups WHERE patient_id = ? AND status IN ('REQUESTED', 'UPCOMING')", "an open appointment (cancel it first)");
        IN_USE.put("SELECT COUNT(*) FROM patient_stays WHERE patient_id = ? AND ended_at IS NULL", "a connected hotel room");
        IN_USE.put("SELECT COUNT(*) FROM patients WHERE guardian_patient_id = ?", "a child registered under it");
    }

    @Transactional(readOnly = true)
    public List<Patient> hidden() {
        return patients.findByHiddenAtIsNotNullOrderByHiddenAtDesc();
    }

    @Transactional
    public Patient hide(Long id, String reason, Long userId) {
        Patient patient = get(id);
        if (patient.isHidden()) return patient;
        List<String> used = IN_USE.entrySet().stream()
                .filter(e -> jdbc.queryForObject(e.getKey(), Long.class, id) > 0).map(Map.Entry::getValue).toList();
        if (!used.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "This record is in use and cannot be hidden. It has " + String.join(", ", used) + ".");
        }
        patient.hide(reason.trim(), userId);
        return patients.save(patient);
    }

    @Transactional
    public Patient restore(Long id) {
        Patient patient = get(id);
        patient.restore();
        return patients.save(patient);
    }

    @Transactional(readOnly = true)
    public List<Patient> search(String q) {
        return (q == null || q.isBlank()) ? patients.findByMergedIntoIdIsNullAndHiddenAtIsNullOrderByFullNameAsc() : patients.search(q.trim());
    }

    /** Used by other modules too (encounters, follow-ups, intake forms): 404 if the patient does not exist. */
    @Transactional(readOnly = true)
    public Patient get(Long id) {
        return patients.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Patient " + id + " not found."));
    }

    @Transactional
    public Patient create(PatientRequest request) {
        check(request, null);
        return patients.save(new Patient(request));
    }

    /** What the form's own rules cannot see: the dates of the stay together, and who the guardian is. */
    void check(PatientRequest request, Long id) {
        String problem = request.stayProblem(LocalDate.now());
        if (problem != null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, problem);
        Long guardian = request.guardianPatientId();
        if (guardian == null) return;
        if (guardian.equals(id)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A patient cannot be their own guardian.");
        if (get(guardian).isChildOn(LocalDate.now())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The guardian must be an adult (18 or older).");
        }
    }

    /** The clinic edits its own record; the hotel's stay is hotel data and neither read nor changed here. */
    @Transactional
    public Patient update(Long id, PatientRequest request) {
        check(request, id);
        Patient patient = get(id);
        patient.update(request);
        return patients.save(patient);
    }

    /** Called by the intake-form module (Marvey): answers from the form are saved in the record. */
    @Transactional
    public Patient applyIntakeAnswers(Long id, String allergies, String chronicDiseases, String currentMedicines) {
        Patient patient = get(id);
        patient.applyIntakeAnswers(allergies, chronicDiseases, currentMedicines);
        return patients.save(patient);
    }
}
