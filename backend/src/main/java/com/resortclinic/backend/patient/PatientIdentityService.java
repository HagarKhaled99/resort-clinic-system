package com.resortclinic.backend.patient;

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

/**
 * Duplicate detection across patient types and registration routes (gap G1, Flyway V27).
 *
 *  - Possible duplicates: the same passport / ID number (any patient type), the same name + date of birth, or the same
 *    phone + date of birth.
 *  - Nothing is ever merged on name + date of birth alone. A nurse or the doctor decides: at registration the clinic is
 *    shown the candidates first (409) and either opens the existing record or confirms "a different person"; records made
 *    by the room portal or the hotel's employee registration are listed for review (patient_identity_reviews).
 *  - "Same person" (staff decision) moves visits, appointments, intake forms, stays, emergency reports and the DSS log to
 *    the kept (older) record and marks the newer one merged_into_id – it stays in the database, hidden from lists.
 */
@Service
public class PatientIdentityService {

    public record Candidate(Long id, String fullName, LocalDate dateOfBirth, String patientType, String placeOfStay,
                            String room, String phone, String matchBasis) {
    }

    public record Review(Long id, String status, String route, String matchBasis, LocalDateTime createdAt,
                         Candidate newer, Candidate existing, String decidedBy, LocalDateTime decidedAt, String note) {
    }

    private final PatientRepository patients;
    private final JdbcTemplate jdbc;

    public PatientIdentityService(PatientRepository patients, JdbcTemplate jdbc) {
        this.patients = patients;
        this.jdbc = jdbc;
    }

    /** Records that may be the same person (merged records excluded). */
    @Transactional(readOnly = true)
    public List<Candidate> candidates(String fullName, LocalDate dateOfBirth, String phone, String passportNumber, Long excludeId) {
        Map<Long, Candidate> found = new LinkedHashMap<>();
        String passport = Patient.normalPassport(passportNumber);
        if (passport != null) {
            for (Patient p : patients.findByPassportNumber(passport)) add(found, p, "same passport / ID number", excludeId);
        }
        if (dateOfBirth != null) {
            String name = normalName(fullName);
            String digits = digits(phone);
            for (Patient p : patients.findByDateOfBirth(dateOfBirth)) {
                if (name != null && name.equals(normalName(p.getFullName()))) add(found, p, "same name and date of birth", excludeId);
                else if (digits != null && digits.equals(digits(p.getPhone()))) add(found, p, "same phone and date of birth", excludeId);
            }
        }
        return new ArrayList<>(found.values());
    }

    /** A record was made although it may duplicate others: list it for a clinic decision. */
    @Transactional
    public void openReviews(Long newPatientId, List<Candidate> candidates, String route) {
        for (Candidate c : candidates) {
            jdbc.update("INSERT INTO patient_identity_reviews (patient_id, candidate_patient_id, match_basis, route) VALUES (?, ?, ?, ?)",
                    newPatientId, c.id(), c.matchBasis(), route);
        }
    }

    /** At registration the nurse confirmed "a different person": the decision is kept. */
    @Transactional
    public void recordDifferent(Long newPatientId, List<Candidate> candidates, String route, Long userId) {
        for (Candidate c : candidates) {
            jdbc.update("""
                    INSERT INTO patient_identity_reviews (patient_id, candidate_patient_id, match_basis, route, status,
                                                          decided_by, decided_at, note)
                    VALUES (?, ?, ?, ?, 'DIFFERENT', ?, CURRENT_TIMESTAMP, 'Confirmed as a different person at registration')""",
                    newPatientId, c.id(), c.matchBasis(), route, userId);
        }
    }

    @Transactional(readOnly = true)
    public List<Review> reviews(String status) {
        String where = status == null || status.isBlank() ? "" : " WHERE r.status = ?";
        Object[] args = status == null || status.isBlank() ? new Object[0] : new Object[] {status.trim().toUpperCase()};
        return jdbc.query("""
                SELECT r.*, u.full_name AS decided_name FROM patient_identity_reviews r
                LEFT JOIN users u ON u.id = r.decided_by""" + where + " ORDER BY r.id DESC", (rs, n) -> {
            java.sql.Timestamp decided = rs.getTimestamp("decided_at");
            return new Review(rs.getLong("id"), rs.getString("status"), rs.getString("route"), rs.getString("match_basis"),
                    rs.getTimestamp("created_at").toLocalDateTime(), summary(rs.getLong("patient_id"), rs.getString("match_basis")),
                    summary(rs.getLong("candidate_patient_id"), rs.getString("match_basis")), rs.getString("decided_name"),
                    decided == null ? null : decided.toLocalDateTime(), rs.getString("note"));
        }, args);
    }

    /** Staff decision on an open review. SAME_PERSON merges the newer record into the existing one. */
    @Transactional
    public Review decide(Long reviewId, String decision, String note, Long userId) {
        Map<String, Object> review = jdbc.queryForList("SELECT * FROM patient_identity_reviews WHERE id = ?", reviewId)
                .stream().findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Review not found."));
        if (!"OPEN".equals(review.get("status"))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This possible duplicate was already decided.");
        }
        String d = decision == null ? "" : decision.trim().toUpperCase();
        if (!d.equals("SAME_PERSON") && !d.equals("DIFFERENT")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Decision must be SAME_PERSON or DIFFERENT.");
        }
        long newer = ((Number) review.get("patient_id")).longValue();
        long kept = ((Number) review.get("candidate_patient_id")).longValue();
        if (d.equals("SAME_PERSON")) merge(newer, kept);
        jdbc.update("UPDATE patient_identity_reviews SET status = ?, decided_by = ?, decided_at = CURRENT_TIMESTAMP, note = ? WHERE id = ?",
                d, userId, note == null || note.isBlank() ? null : note.trim(), reviewId);
        if (d.equals("SAME_PERSON")) {   // other open reviews of the merged record are void now
            jdbc.update("""
                    UPDATE patient_identity_reviews SET status = 'DIFFERENT', decided_by = ?, decided_at = CURRENT_TIMESTAMP,
                           note = 'Closed: the record was merged into another one' WHERE status = 'OPEN' AND (patient_id = ? OR candidate_patient_id = ?)""",
                    userId, newer, newer);
        }
        return reviews(null).stream().filter(r -> r.id().equals(reviewId)).findFirst().orElseThrow();
    }

    private void merge(long newer, long kept) {
        Patient from = patients.findById(newer).orElseThrow();
        Patient into = patients.findById(kept).orElseThrow();
        if (from.getMergedIntoId() != null || into.getMergedIntoId() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "One of the records was already merged.");
        }
        Integer accounts = jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE patient_id IN (?, ?)", Integer.class, newer, kept);
        if (accounts != null && accounts > 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Both records have a portal account – ask the hotel to deactivate one first.");
        }
        for (String table : List.of("encounters", "follow_ups", "intake_forms", "guest_stays", "dss_alert_log", "users")) {
            jdbc.update("UPDATE " + table + " SET patient_id = ? WHERE patient_id = ?", kept, newer);
        }
        jdbc.update("UPDATE emergency_alerts SET reporter_patient_id = ? WHERE reporter_patient_id = ?", kept, newer);
        from.mergeInto(kept);
        patients.save(from);
    }

    private Candidate summary(Long id, String basis) {
        Patient p = patients.findById(id).orElseThrow();
        return new Candidate(p.getId(), p.getFullName(), p.getDateOfBirth(), p.getPatientType().name(), p.getPlaceOfStay(),
                p.getRoom(), p.getPhone(), basis);
    }

    private static void add(Map<Long, Candidate> found, Patient p, String basis, Long excludeId) {
        if (p.getMergedIntoId() != null || p.getId().equals(excludeId) || found.containsKey(p.getId())) return;
        found.put(p.getId(), new Candidate(p.getId(), p.getFullName(), p.getDateOfBirth(), p.getPatientType().name(),
                p.getPlaceOfStay(), p.getRoom(), p.getPhone(), basis));
    }

    static String normalName(String name) {
        return name == null ? null : name.trim().replaceAll("\\s+", " ").toLowerCase();
    }

    private static String digits(String phone) {
        if (phone == null) return null;
        String d = phone.replaceAll("\\D", "");
        return d.length() < 6 ? null : d;
    }
}
