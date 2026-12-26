package com.resortclinic.backend.dss;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * The rule knowledge base (dss_rules + dss_rule_history, Flyway V23) and the approval workflow.
 *
 * Safety rules of this class:
 *  - A rule is used for patients only when it is APPROVED for the version in force ({@link DssRule#approved()}).
 *  - Demo mode shows PENDING rules too, labelled "pending physician approval", but only when BOTH the setting
 *    DSS_DEMO_MODE=true and the marker of the synthetic demo data (dss_environment.DEMO_DATA, db/demo V907) exist.
 *    A real database never has the marker, so demo mode cannot bypass the approval there. Demo mode never approves.
 *  - DSS_TRIAL_MODE=true (default off) shows them the same way, labelled, while the clinic's doctor tries the system
 *    with made-up patients. Rejected rules stay silent. Remove the setting before real patients are treated.
 *  - Any change to a rule (wording or parameters) raises its version and makes it PENDING again.
 *  - Every creation, change, approval and rejection is kept in dss_rule_history (who, when, why, snapshot).
 */
@Service
public class DssKnowledgeBase {

    private static final String SELECT = """
            SELECT r.*, u.full_name AS approved_by_name FROM dss_rules r LEFT JOIN users u ON u.id = r.approved_by
            """;

    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final boolean demoSetting;
    private final boolean trialSetting;

    public DssKnowledgeBase(JdbcTemplate jdbc, ObjectMapper json,
                            @Value("${app.dss.demo-mode:${DSS_DEMO_MODE:false}}") boolean demoSetting,
                            @Value("${app.dss.trial-mode:${DSS_TRIAL_MODE:false}}") boolean trialSetting) {
        this.jdbc = jdbc;
        this.json = json;
        this.demoSetting = demoSetting;
        this.trialSetting = trialSetting;
    }

    /** All rules, by code (one database read per evaluation). */
    @Transactional(readOnly = true)
    public Map<String, DssRule> rules() {
        Map<String, DssRule> byCode = new LinkedHashMap<>();
        jdbc.query(SELECT + " ORDER BY r.category, r.id", (rs, n) -> map(rs)).forEach(r -> byCode.put(r.code(), r));
        return byCode;
    }

    @Transactional(readOnly = true)
    public DssRule rule(String code) {
        return jdbc.query(SELECT + " WHERE r.code = ?", (rs, n) -> map(rs), code).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Rule " + code + " not found."));
    }

    /** Pending rules are shown (labelled) only in the demo environment or during the doctor's trial – see the class comment. */
    public boolean demoMode() {
        return trialSetting || demoEnvironment();
    }

    /** The setting and the synthetic demo data: the rules page is then a plain list, without approve / reject. */
    public boolean demoEnvironment() {
        if (!demoSetting) return false;
        Integer marker = jdbc.queryForObject(
                "SELECT COUNT(*) FROM dss_environment WHERE setting = 'DEMO_DATA' AND val = 'true'", Integer.class);
        return marker != null && marker > 0;
    }

    /** Starts one evaluation: the rules as they are now, and whether pending rules may be shown. */
    public DssEvaluation evaluation() {
        return new DssEvaluation(rules(), demoMode());
    }

    public record HistoryEntry(Long id, int ruleVersion, String action, String userName, java.time.LocalDateTime actedAt,
                               String comment, String snapshot) {
    }

    @Transactional(readOnly = true)
    public List<HistoryEntry> history(String code) {
        DssRule rule = rule(code);
        return jdbc.query("""
                SELECT h.*, u.full_name FROM dss_rule_history h LEFT JOIN users u ON u.id = h.user_id
                WHERE h.rule_id = ? ORDER BY h.id DESC""", (rs, n) -> new HistoryEntry(rs.getLong("id"),
                rs.getInt("rule_version"), rs.getString("action"), rs.getString("full_name"),
                rs.getTimestamp("acted_at").toLocalDateTime(), rs.getString("comment"), rs.getString("snapshot")), rule.id());
    }

    /**
     * The doctor approves the version they reviewed. {@code version} must be the version in force, so a rule changed
     * after the doctor opened it is not approved by mistake.
     */
    @Transactional
    public DssRule approve(String code, int version, Long doctorId, String comment) {
        DssRule rule = rule(code);
        requireVersion(rule, version);
        if ("NONE".equals(rule.evidenceType())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Rule " + code + " has no logic yet (its source could not be retrieved) – there is nothing to approve.");
        }
        jdbc.update("""
                UPDATE dss_rules SET approval_status = 'APPROVED', approved_version = version, approved_by = ?,
                       approved_at = CURRENT_TIMESTAMP WHERE id = ?""", doctorId, rule.id());
        history(rule.id(), rule.version(), "APPROVED", doctorId, comment, null);
        return rule(code);
    }

    @Transactional
    public DssRule reject(String code, int version, Long doctorId, String comment) {
        DssRule rule = rule(code);
        requireVersion(rule, version);
        if (comment == null || comment.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Give the reason for rejecting the rule.");
        }
        jdbc.update("""
                UPDATE dss_rules SET approval_status = 'REJECTED', approved_version = NULL, approved_by = NULL,
                       approved_at = NULL WHERE id = ?""", rule.id());
        history(rule.id(), rule.version(), "REJECTED", doctorId, comment, null);
        return rule(code);
    }

    /**
     * The doctor changes the wording or the parameters (thresholds). The rule gets a new version and is PENDING again –
     * also when it was approved – so the change itself has to be approved.
     */
    @Transactional
    public DssRule change(String code, int version, String recommendation, String parametersJson, Long doctorId,
                          String comment) {
        DssRule rule = rule(code);
        requireVersion(rule, version);
        String params = parametersJson == null || parametersJson.isBlank() ? null : parametersJson.trim();
        if (params != null) {
            try {
                JsonNode parsed = json.readTree(params);
                if (!parsed.isObject()) throw new IllegalArgumentException("not an object");
            } catch (RuntimeException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Parameters must be a JSON object.");
            }
        }
        String text = recommendation == null || recommendation.isBlank() ? rule.recommendation() : recommendation.trim();
        String snapshot = "before v" + rule.version() + ": recommendation=" + rule.recommendation() + " | parameters="
                + rule.parametersJson();
        jdbc.update("""
                UPDATE dss_rules SET version = version + 1, recommendation = ?, parameters = ?, approval_status = 'PENDING',
                       updated_at = CURRENT_TIMESTAMP WHERE id = ?""", text, params, rule.id());
        history(rule.id(), rule.version() + 1, "CHANGED", doctorId, comment,
                snapshot.length() > 4000 ? snapshot.substring(0, 4000) : snapshot);
        return rule(code);
    }

    private static void requireVersion(DssRule rule, int version) {
        if (rule.version() != version) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Rule " + rule.code() + " changed (now version "
                    + rule.version() + "). Review the new version first.");
        }
    }

    private void history(Long ruleId, int version, String action, Long userId, String comment, String snapshot) {
        jdbc.update("INSERT INTO dss_rule_history (rule_id, rule_version, action, user_id, comment, snapshot) VALUES (?, ?, ?, ?, ?, ?)",
                ruleId, version, action, userId, comment == null || comment.isBlank() ? null : comment.trim(), snapshot);
    }

    private DssRule map(ResultSet rs) throws SQLException {
        String params = rs.getString("parameters");
        JsonNode parsed = params == null ? null : json.readTree(params);
        Timestamp approvedAt = rs.getTimestamp("approved_at");
        java.sql.Date accessed = rs.getDate("source_accessed");
        Object av = rs.getObject("approved_version");
        Integer approvedVersion = av == null ? null : ((Number) av).intValue();
        return new DssRule(rs.getLong("id"), rs.getString("code"), rs.getInt("version"), rs.getString("category"),
                rs.getString("title"), rs.getString("evidence_type"), rs.getString("severity"), rs.getString("population"),
                rs.getString("condition_text"), rs.getString("recommendation"), params, parsed,
                rs.getString("source_title"), rs.getString("source_section"), rs.getString("source_url"),
                rs.getString("source_version"), accessed == null ? null : accessed.toLocalDate(),
                rs.getString("source_status"), rs.getString("approval_status"), approvedVersion,
                rs.getString("approved_by_name"), approvedAt == null ? null : approvedAt.toLocalDateTime(),
                rs.getTimestamp("updated_at").toLocalDateTime());
    }
}
