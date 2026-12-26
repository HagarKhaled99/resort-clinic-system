package com.resortclinic.backend.dss;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.resortclinic.backend.dss.DssEvaluation.DssAlert;

/**
 * dss_alert_log (Flyway V26): what was shown when a visit was saved, and which critical alerts the doctor confirmed (with
 * the reason). Rule CDS-14: the same alert for the same patient within the window is shown as "already alerted" (no new
 * dialog) – unless the patient is worse (a higher score than last time), which alerts again.
 */
@Service
public class DssAlertLog {

    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("d MMM HH:mm", Locale.ENGLISH);

    private final JdbcTemplate jdbc;

    public DssAlertLog(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private record Previous(LocalDateTime shownAt, Integer score) {
    }

    /** Marks repeats (see the class comment). Alerts below WARNING are never marked. */
    @Transactional(readOnly = true)
    public List<DssAlert> markRepeats(Long patientId, List<DssAlert> alerts, Long currentEncounterId, DssEvaluation ev) {
        if (patientId == null || !ev.usable("CDS-14")) return alerts;
        int hours = ev.rule("CDS-14").intParam("windowHours", 24);
        LocalDateTime since = LocalDateTime.now().minusHours(hours);
        List<DssAlert> out = new ArrayList<>();
        for (DssAlert a : alerts) {
            if (a.rank() < 1) {
                out.add(a);
                continue;
            }
            String sql = """
                    SELECT shown_at, score FROM dss_alert_log
                    WHERE patient_id = ? AND rule_code = ? AND COALESCE(subject, '') = ? AND shown_at >= ?""";
            List<Object> args = new ArrayList<>(List.of(patientId, a.ruleCode(), a.subject() == null ? "" : a.subject(),
                    java.sql.Timestamp.valueOf(since)));
            if (currentEncounterId != null) {   // a saved visit looked at again does not repeat itself
                sql += " AND (encounter_id IS NULL OR encounter_id <> ?)";
                args.add(currentEncounterId);
            }
            List<Previous> previous = jdbc.query(sql + " ORDER BY shown_at DESC",
                    (rs, n) -> new Previous(rs.getTimestamp("shown_at").toLocalDateTime(), rs.getObject("score", Integer.class)),
                    args.toArray());
            if (previous.isEmpty()) {
                out.add(a);
            } else {
                Previous last = previous.get(0);
                if (a.score() != null && last.score() != null && a.score() > last.score()) {
                    out.add(a.withRepeat("Worse than at " + WHEN.format(last.shownAt()) + " (" + last.score() + " → "
                            + a.score() + ") – alerting again.", a.severity()));
                } else {
                    out.add(a.withRepeat("Already alerted at " + WHEN.format(last.shownAt()) + " – no change since.", "INFO"));
                }
            }
        }
        return out;
    }

    /**
     * Saves what was shown for a saved visit. Pure repeats ("already alerted") are not saved again, so the window is
     * counted from the first alert. acknowledgements: "ruleCode|subject" -> the doctor's reason (may be empty).
     */
    @Transactional
    public void record(Long patientId, Long encounterId, List<DssAlert> alerts, Map<String, String> acknowledgements,
                       Long userId) {
        for (DssAlert a : alerts) {
            boolean pureRepeat = a.repeatNote() != null && a.repeatNote().startsWith("Already");
            if (a.rank() < 1 || pureRepeat) continue;
            String key = a.ruleCode() + "|" + (a.subject() == null ? "" : a.subject());
            boolean acknowledged = acknowledgements.containsKey(key) || acknowledgements.containsKey(a.ruleCode() + "|");
            String reason = acknowledgements.getOrDefault(key, acknowledgements.get(a.ruleCode() + "|"));
            jdbc.update("""
                    INSERT INTO dss_alert_log (patient_id, encounter_id, rule_code, rule_version, rule_status, severity,
                                               subject, score, message, user_id, acknowledged, override_reason)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                    patientId, encounterId, a.ruleCode(), a.ruleVersion(), a.pendingApproval() ? "PENDING" : MedicationSafetyService.ALLERGY.equals(a.ruleCode()) ? "BUILT-IN" : "APPROVED",
                    a.severity(), truncate(a.subject(), 100), a.score(), truncate(a.message(), 1000), userId, acknowledged,
                    reason == null || reason.isBlank() ? null : truncate(reason.trim(), 500));
        }
    }

    public record Acknowledged(String ruleCode, String subject, String message, String reason) {
    }

    /** What the doctor already acknowledged for a saved visit – not asked again while the finding is the same. */
    @Transactional(readOnly = true)
    public List<Acknowledged> acknowledgedFor(Long encounterId) {
        return jdbc.query("SELECT rule_code, subject, message, override_reason FROM dss_alert_log WHERE encounter_id = ? AND acknowledged = TRUE ORDER BY id",
                (rs, n) -> new Acknowledged(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)), encounterId);
    }

    /** The finding (same rule, same medicine, same text) was acknowledged for this visit before. */
    public static boolean isAcknowledged(List<Acknowledged> before, DssAlert a) {
        return before.stream().anyMatch(b -> b.ruleCode().equals(a.ruleCode())
                && java.util.Objects.equals(b.subject(), truncate(a.subject(), 100)) && b.message().equals(truncate(a.message(), 1000))
                && (!"CRITICAL".equals(a.severity()) || b.reason() != null));
    }

    public record LogEntry(Long id, Long encounterId, String ruleCode, int ruleVersion, String ruleStatus, String severity,
                           String subject, Integer score, String message, LocalDateTime shownAt, boolean acknowledged,
                           String overrideReason) {
    }

    @Transactional(readOnly = true)
    public List<LogEntry> forPatient(Long patientId) {
        return jdbc.query("SELECT * FROM dss_alert_log WHERE patient_id = ? ORDER BY id DESC", (rs, n) -> new LogEntry(
                rs.getLong("id"), rs.getObject("encounter_id", Long.class), rs.getString("rule_code"),
                rs.getInt("rule_version"), rs.getString("rule_status"), rs.getString("severity"), rs.getString("subject"),
                rs.getObject("score", Integer.class), rs.getString("message"),
                rs.getTimestamp("shown_at").toLocalDateTime(), rs.getBoolean("acknowledged"),
                rs.getString("override_reason")), patientId);
    }

    private static String truncate(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }
}
