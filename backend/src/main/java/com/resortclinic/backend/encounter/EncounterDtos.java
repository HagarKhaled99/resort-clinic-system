package com.resortclinic.backend.encounter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnore;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.FutureOrPresent;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class EncounterDtos {

    static final String PRESSURE_ORDER = "Please check the blood pressure: the upper value must be higher than the lower one.";

    private EncounterDtos() {
    }

    static boolean pressureInOrder(Integer systolic, Integer diastolic) {
        return systolic == null || diastolic == null || systolic > diastolic;
    }

    public record VitalSignsDto(
            @DecimalMin("30") @DecimalMax("44") BigDecimal temperature,
            @Min(50) @Max(260) Integer systolic,
            @Min(30) @Max(160) Integer diastolic,
            @Min(20) @Max(250) Integer pulse,
            @Min(5) @Max(60) Integer respiratoryRate,
            @Min(50) @Max(100) Integer spo2,
            @DecimalMin("1") @DecimalMax("300") BigDecimal weight,
            @Pattern(regexp = "(?i)[ACVPU]", message = "Consciousness must be A, C, V, P or U") String consciousness,
            Boolean onOxygen,
            @Min(1) @Max(2) Integer spo2Scale,
            List<@Pattern(regexp = "rr|spo2|sbp|pulse|consciousness|temp") String> unobtainable) {

        /** The seven values of the first version (older callers and tests). */
        public VitalSignsDto(BigDecimal temperature, Integer systolic, Integer diastolic, Integer pulse,
                             Integer respiratoryRate, Integer spo2, BigDecimal weight) {
            this(temperature, systolic, diastolic, pulse, respiratoryRate, spo2, weight, null, null, null, List.of());
        }

        /** The two numbers of one measurement written the wrong way round (80 / 120). */
        @JsonIgnore
        @AssertTrue(message = PRESSURE_ORDER)
        public boolean isPressureInOrder() {
            return pressureInOrder(systolic, diastolic);
        }
    }

    /**
     * One line of the prescription. A medicine of the stock has medicationId; any other has its name, with the active
     * ingredient when it is known and rxcui when it was chosen in the catalogue. id: a saved line that is being corrected.
     * dispensed: handed out by the clinic (default for a stock medicine) – only then units leave the stock.
     */
    public record PrescriptionRequest(Long id, Long medicationId, @Size(max = 100) String name,
                                      @Size(max = 300) String activeIngredient, @Size(max = 60) String strength,
                                      @Min(1) @Max(10_000) Integer quantity, @Size(max = 100) String dose, @Size(max = 100) String frequency,
                                      @Min(1) @Max(365) Integer durationDays, @Size(max = 40) String route,
                                      @Size(max = 500) String instructions, Boolean dispensed, @Size(max = 20) String rxcui) {
    }

    /** A laboratory test or imaging the doctor decided to request. */
    public record InvestigationRequest(@NotBlank @Size(max = 300) String label, @NotNull EncounterItem.Category category) {
    }

    /** What the doctor did with one suggestion of the decision support (kept in dss_suggestion_decisions). */
    public record SuggestionDecision(@NotBlank @Size(max = 20) String ruleCode, int ruleVersion,
                                     @NotBlank @Pattern(regexp = "DIAGNOSIS|INVESTIGATION") String kind,
                                     @NotBlank @Size(max = 300) String suggestion,
                                     @NotBlank @Pattern(regexp = "ACCEPTED|EDITED|REJECTED") String decision,
                                     @Size(max = 300) String finalLabel, @Size(max = 300) String reason) {
    }

    /** "Follow-up: Yes" in the encounter form. Saved once, in the shared follow-up list. */
    public record FollowUpRequest(@NotNull @FutureOrPresent(message = "Follow-up: the date is in the past.") LocalDate date, @NotNull LocalTime time,
                                  @NotBlank @Size(max = 300) String reason) {
    }

    /**
     * POST /api/encounters and PUT /api/encounters/{id}. Patient and main complaint are mandatory (the page also asks for the
     * management, which is a line of the notes); no classification = "Other". complaint / diagnosis / treatment / instructions as one text are still
     * accepted from older callers; the lists win when both are sent.
     * revision (PUT): the visit as it was when the form was opened.
     * fromFollowUpId is set when the visit was opened with "Start visit" on the Follow-Ups page.
     */
    public record CreateRequest(
            @NotNull Long patientId,
            @Size(max = 2000) String complaint,
            @Size(max = 2000) String history,
            @Size(max = 4000) String examination,
            @Size(max = 60) String classification,
            @Size(max = 2000) String diagnosis,
            Encounter.DiagnosisStatus diagnosisStatus,
            @Size(max = 4000) String treatment,
            @Size(max = 4000) String instructions,
            @Size(max = 1000) String notes,
            @Valid VitalSignsDto vitalSigns,
            @Valid @Size(max = 30) List<PrescriptionRequest> prescriptions,
            @Valid FollowUpRequest followUp,
            Long fromFollowUpId,
            Encounter.PregnancyStatus pregnancyStatus,
            @Min(1) @Max(45) Integer gestationWeeks,
            @Valid List<AlertAcknowledgement> acknowledgedAlerts,
            @Size(max = 64) String submissionId,
            Long nurseVitalSignsId,     // the nurse's pre-visit measurement the doctor reviewed in this form (V34)
            @Size(max = 30) List<@NotBlank @Size(max = 300) String> mainComplaints,
            @Size(max = 30) List<@NotBlank @Size(max = 300) String> diagnoses,
            @Size(max = 30) List<@NotBlank @Size(max = 300) String> suspectedDiagnoses,
            @Size(max = 30) List<@NotBlank @Size(max = 300) String> treatments,
            @Size(max = 40) List<@NotBlank @Size(max = 300) String> furtherInstructions,
            @Valid @Size(max = 40) List<InvestigationRequest> investigations,
            @Valid @Size(max = 60) List<SuggestionDecision> suggestionDecisions,
            Integer revision) {
    }

    /** A critical DSS alert the doctor confirmed before saving, with the optional reason (kept in dss_alert_log). */
    public record AlertAcknowledgement(@NotBlank @Size(max = 20) String ruleCode, @Size(max = 100) String subject,
                                       @Size(max = 500) String reason) {
    }

    public record PrescriptionDto(Long id, Long medicationId, String medicationName, Integer quantity, String dose,
                                  String frequency, Integer durationDays, String source, boolean dispensed,
                                  String activeIngredient, String strength, String route, String instructions, String rxcui) {
    }

    public record EncounterDto(
            Long id, Long patientId, Long doctorId, LocalDateTime visitDateTime, String classification,
            String complaint, String history, String examination, String diagnosis, String diagnosisStatus,
            String treatment, String instructions, String notes, VitalSignsDto vitalSigns,
            List<String> vitalSignWarnings, List<PrescriptionDto> prescriptions,
            Long fromFollowUpId, Long plannedFollowUpId, List<String> warnings,
            String pregnancyStatus, Integer gestationWeeks, List<String> mainComplaints, List<String> diagnoses,
            List<String> suspectedDiagnoses, List<String> treatments, List<String> furtherInstructions,
            List<InvestigationRequest> investigations, int revision, LocalDateTime updatedAt) {
    }
}
