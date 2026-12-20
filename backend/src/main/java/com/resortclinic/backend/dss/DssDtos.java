package com.resortclinic.backend.dss;

import java.util.List;

import com.resortclinic.backend.dss.DssEvaluation.DssAlert;
import com.resortclinic.backend.encounter.Encounter.PregnancyStatus;
import com.resortclinic.backend.encounter.EncounterDtos.VitalSignsDto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Requests and answers of /api/dss/** (DssController). */
public final class DssDtos {

    private DssDtos() {
    }

    /** The visit form as it is now (values are NOT range-checked here: the DSS flags them instead of rejecting them). */
    public record ClinicalRequest(@NotNull Long patientId, VitalSignsDto vitalSigns, PregnancyStatus pregnancyStatus,
                                  @Min(1) @Max(45) Integer gestationWeeks, Long encounterId,
                                  @Size(max = 500) String complaint) {
    }

    public record RelevantHistory(String allergyStatus, String allergies, String chronicDiseases, String currentMedicines) {
    }

    /** status: CALCULATED, INCOMPLETE, NOT_APPLICABLE (under 16 / pregnancy), NOT_RECORDED, WITHHELD (rule not approved). */
    public record News2View(String status, Integer total, Integer scale, List<News2.Part> parts, List<String> missing,
                            String note) {
    }

    public record ClinicalResult(List<DssAlert> alerts, News2View news2, RelevantHistory history, String pregnancyStatusUsed,
                                 List<String> withheldRules, boolean demoMode) {
    }

    public record MedicationRequest(@NotNull Long patientId, @NotNull @Size(max = 20) List<Long> medicationIds,
                                    PregnancyStatus pregnancyStatus, @Min(1) @Max(45) Integer gestationWeeks) {
    }

    /** One prescription line. result: ISSUES_FOUND, CHECK_INCOMPLETE, CHECKED_NO_ISSUES. */
    public record MedicationLine(Long medicationId, String medicationName, String route, String labelMatch, String labelTitle,
                                 String labelSetId, String labelVersion, String labelNote, List<String> ingredients,
                                 String result, List<DssAlert> alerts, List<String> incomplete) {
    }

    public record MedicationResult(List<MedicationLine> lines, List<String> withheldRules, boolean demoMode) {
    }
}
