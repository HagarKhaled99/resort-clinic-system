package com.resortclinic.backend.dss;

import java.time.LocalDate;
import java.time.LocalDateTime;

import tools.jackson.databind.JsonNode;

/**
 * One rule of the knowledge base (table dss_rules, Flyway V23). The thresholds are in {@code parameters} (JSON), so a
 * change is a data change that needs a new approval – never a code change.
 */
public record DssRule(
        Long id, String code, int version, String category, String title, String evidenceType, String severity,
        String population, String conditionText, String recommendation, String parametersJson, JsonNode parameters,
        String sourceTitle, String sourceSection, String sourceUrl, String sourceVersion, LocalDate sourceAccessed,
        String sourceStatus, String approvalStatus, Integer approvedVersion, String approvedByName,
        LocalDateTime approvedAt, LocalDateTime updatedAt) {

    /** Approved, and the approval is for the version in force (a later change needs a new approval). */
    public boolean approved() {
        return "APPROVED".equals(approvalStatus) && approvedVersion != null && approvedVersion == version;
    }

    public boolean rejected() {
        return "REJECTED".equals(approvalStatus);
    }

    /** "Possible cluster – experimental threshold" etc.: the screen labels X rules. */
    public boolean experimental() {
        return evidenceType.contains("X");
    }

    public int intParam(String name, int fallback) {
        JsonNode n = parameters == null ? null : parameters.get(name);
        return n == null || n.isNull() ? fallback : n.asInt();
    }

    public double doubleParam(String name, double fallback) {
        JsonNode n = parameters == null ? null : parameters.get(name);
        return n == null || n.isNull() ? fallback : n.asDouble();
    }
}
