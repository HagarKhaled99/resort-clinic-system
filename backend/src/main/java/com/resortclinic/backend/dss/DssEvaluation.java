package com.resortclinic.backend.dss;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * One run of the rule engine. Every candidate alert goes through {@link #emit}: an approved rule is shown; a pending rule
 * is shown only in the demo environment (marked pending); otherwise it is WITHHELD – counted, so the screen can say
 * "n rules pending physician approval were not applied", but never shown as advice.
 */
public final class DssEvaluation {

    public static final List<String> SEVERITY_ORDER = List.of("INFO", "WARNING", "HIGH", "CRITICAL");

    /** What the clinician sees. match: CONFIRMED (structured data) / POSSIBLE (free-text match) / null (not a match). */
    public record DssAlert(String ruleCode, int ruleVersion, String severity, String title, String message, String match,
                           String subject, Integer score, String evidenceType, boolean experimental, String source,
                           String sourceSection, String sourceUrl, boolean pendingApproval, String repeatNote) {

        public DssAlert withRepeat(String note, String newSeverity) {
            return new DssAlert(ruleCode, ruleVersion, newSeverity, title, message, match, subject, score, evidenceType,
                    experimental, source, sourceSection, sourceUrl, pendingApproval, note);
        }

        /** WARNING and above, unless it only repeats what was already shown: the doctor has to acknowledge it. */
        public boolean needsReview() {
            return rank() >= 1 && !(repeatNote != null && repeatNote.startsWith("Already"));
        }

        public int rank() {
            return SEVERITY_ORDER.indexOf(severity);
        }
    }

    private final Map<String, DssRule> rules;
    private final boolean demo;
    private final TreeSet<String> withheld = new TreeSet<>();

    DssEvaluation(Map<String, DssRule> rules, boolean demo) {
        this.rules = rules;
        this.demo = demo;
    }

    public boolean demo() {
        return demo;
    }

    public DssRule rule(String code) {
        return rules.get(code);
    }

    /** The rule may be applied now (approved, or pending in the demo environment). Rejected rules never apply. */
    public boolean usable(String code) {
        DssRule rule = rules.get(code);
        if (rule == null || rule.rejected() || "NONE".equals(rule.evidenceType())) return false;
        return rule.approved() || demo;
    }

    /** Adds the alert if the rule may be applied; otherwise remembers that it was withheld. Returns the alert or null. */
    public DssAlert emit(List<DssAlert> into, String code, String severity, String message, String match, String subject,
                         Integer score) {
        DssRule rule = rules.get(code);
        if (rule == null) return null;
        if (!usable(code)) {
            if (!rule.rejected()) withheld.add(code);
            return null;
        }
        DssAlert alert = new DssAlert(code, rule.version(), severity == null ? rule.severity() : severity, rule.title(),
                message, match, subject, score, rule.evidenceType(), rule.experimental(), rule.sourceTitle(),
                rule.sourceSection(), rule.sourceUrl(), !rule.approved(), null);
        into.add(alert);
        return alert;
    }

    /** Codes of the rules that would have been applied but are not approved (production) – shown as a count only. */
    public List<String> withheld() {
        return new ArrayList<>(withheld);
    }

    /** "{name}" placeholders of a recommendation filled in. */
    public static String fill(String template, Map<String, ?> values) {
        String text = template;
        for (Map.Entry<String, ?> e : values.entrySet()) {
            text = text.replace("{" + e.getKey() + "}", String.valueOf(e.getValue()));
        }
        return text;
    }
}
