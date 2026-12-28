package com.resortclinic.backend.dss;

import java.util.List;

import com.resortclinic.backend.dss.DssEvaluation.DssAlert;
import com.resortclinic.backend.encounter.Encounter.PregnancyStatus;
import com.resortclinic.backend.encounter.EncounterDtos.VitalSignsDto;

import jakarta.validation.Valid;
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
                                  @Size(max = 2000) String complaint) {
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

    /**
     * A medicine of the form, prescribed or only chosen: of the stock (medicationId), of the catalogue (rxcui) or typed by
     * hand (name, and the active ingredient when the doctor knows it). key: the line of the form it belongs to.
     */
    public record MedicineInput(@Size(max = 40) String key, Long medicationId, @Size(max = 100) String name,
                                @Size(max = 300) String activeIngredient, @Size(max = 20) String rxcui,
                                @Size(max = 40) String route) {
    }

    public record MedicationRequest(@NotNull Long patientId, @Size(max = 20) List<Long> medicationIds,
                                    PregnancyStatus pregnancyStatus, @Min(1) @Max(45) Integer gestationWeeks,
                                    @Valid @Size(max = 30) List<MedicineInput> medicines) {

        /** Medicines of the clinic's stock only. */
        public MedicationRequest(Long patientId, List<Long> medicationIds, PregnancyStatus pregnancyStatus, Integer gestationWeeks) {
            this(patientId, medicationIds, pregnancyStatus, gestationWeeks, null);
        }

        public List<MedicineInput> all() {
            List<MedicineInput> all = new java.util.ArrayList<>();
            if (medicationIds != null) medicationIds.forEach(id -> all.add(new MedicineInput(null, id, null, null, null, null)));
            if (medicines != null) all.addAll(medicines);
            return all;
        }
    }

    /**
     * How the medicine was recognised. status: INVENTORY (clinic stock), CATALOG (RxNav), DOCTOR_ENTERED (only the active
     * ingredient the doctor typed was recognised), NOT_IDENTIFIED, UNAVAILABLE (the catalogue did not answer).
     */
    public record Identification(String status, String source, List<String> classes) {
    }

    /** Shown word for word whenever a check could not be completed. */
    public static final String SAFETY_INCOMPLETE = "Medication safety check incomplete – doctor review required.";

    /** One prescription line. result: ISSUES_FOUND, CHECK_INCOMPLETE, CHECKED_NO_ISSUES. safetyNotice: null when complete. */
    public record MedicationLine(Long medicationId, String medicationName, String route, String labelMatch, String labelTitle,
                                 String labelSetId, String labelVersion, String labelNote, List<String> ingredients,
                                 String result, List<DssAlert> alerts, List<String> incomplete, String key,
                                 Identification identification, String safetyNotice) {
    }

    public record MedicationResult(List<MedicationLine> lines, List<String> withheldRules, boolean demoMode) {
    }

    /** findings: main complaints, history, examination and what the doctor wrote – as separate texts. */
    public record SuggestionRequest(@NotNull Long patientId, @Size(max = 100) List<@Size(max = 4000) String> findings,
                                    VitalSignsDto vitalSigns) {
    }

    /**
     * kind: DIAGNOSIS (suspected) or INVESTIGATION (with its category). approvalStatus: PENDING only in the synthetic demo.
     * urgent: the rule describes an emergency and is shown first. noRoutineTests: the source says that usually no test is needed.
     * context: what the patient's record adds. alsoFor: titles of other rules that suggest the same thing (listed only once).
     * findings: what is present – two ways to say the same (fever, temperature 39) are one entry. absent: written as absent or
     * measured outside the rule's limit. missing: neither – unknown is never treated as normal. action: what to do now (emergencies).
     * notes: why the signs together are taken more seriously. purpose, purposeUrl: what a test is for.
     */
    public record Suggestion(String ruleCode, int ruleVersion, String kind, String label, String category, String title,
                             List<String> findings, List<String> missing, String limitations, String source, String sourceSection,
                             String sourceUrl, String sourceVersion, String approvalStatus, boolean urgent, boolean noRoutineTests,
                             List<String> context, List<String> alsoFor, List<String> absent, String action, List<String> notes,
                             String purpose, String purposeUrl) {
    }

    /** understood: words of the visit that were read as another word (medical synonym, Arabic, one wrong letter). */
    public record SuggestionResult(List<Suggestion> suggestions, List<String> withheldRules, boolean demoMode,
                                   List<ClinicalWords.Understood> understood) {
    }
}
