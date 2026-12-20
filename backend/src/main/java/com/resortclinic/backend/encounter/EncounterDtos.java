package com.resortclinic.backend.encounter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class EncounterDtos {

    private EncounterDtos() {
    }

    public record VitalSignsDto(
            BigDecimal temperature,
            @Min(50) @Max(260) Integer systolic,
            @Min(30) @Max(160) Integer diastolic,
            @Min(20) @Max(250) Integer pulse,
            @Min(5) @Max(60) Integer respiratoryRate,
            @Min(50) @Max(100) Integer spo2,
            BigDecimal weight,
            @Pattern(regexp = "(?i)[ACVPU]", message = "Consciousness must be A, C, V, P or U") String consciousness,
            Boolean onOxygen,
            @Min(1) @Max(2) Integer spo2Scale,
            List<@Pattern(regexp = "rr|spo2|sbp|pulse|consciousness|temp") String> unobtainable) {

        /** The seven values of the first version (older callers and tests). */
        public VitalSignsDto(BigDecimal temperature, Integer systolic, Integer diastolic, Integer pulse,
                             Integer respiratoryRate, Integer spo2, BigDecimal weight) {
            this(temperature, systolic, diastolic, pulse, respiratoryRate, spo2, weight, null, null, null, List.of());
        }
    }

    /** One line of the prescription box (TA comments 7 and 9). */
    public record PrescriptionRequest(@NotNull Long medicationId, @NotNull @Min(1) Integer quantity,
                                      @Size(max = 60) String dose, @Size(max = 60) String frequency,
                                      @Min(1) Integer durationDays) {
    }

    /** "Follow-up: Yes" in the encounter form. Saved once, in the shared follow-up list. */
    public record FollowUpRequest(@NotNull LocalDate date, @NotNull LocalTime time,
                                  @NotBlank @Size(max = 300) String reason) {
    }

    /**
     * POST /api/encounters. Patient, complaint, classification and diagnosis are mandatory.
     * fromFollowUpId is set when the visit was opened with "Start visit" on the Follow-Ups page.
     */
    public record CreateRequest(
            @NotNull Long patientId,
            @NotBlank @Size(max = 500) String complaint,
            @Size(max = 1000) String history,
            @Size(max = 1000) String examination,
            @NotBlank String classification,
            @NotBlank @Size(max = 200) String diagnosis,
            Encounter.DiagnosisStatus diagnosisStatus,
            @Size(max = 1000) String treatment,
            @Size(max = 1000) String instructions,
            @Size(max = 1000) String notes,
            @Valid VitalSignsDto vitalSigns,
            @Valid List<PrescriptionRequest> prescriptions,
            @Valid FollowUpRequest followUp,
            Long fromFollowUpId,
            Encounter.PregnancyStatus pregnancyStatus,
            @Min(1) @Max(45) Integer gestationWeeks,
            @Valid List<AlertAcknowledgement> acknowledgedAlerts,
            @Size(max = 64) String submissionId,
            Long nurseVitalSignsId) {   // the nurse's pre-visit measurement the doctor reviewed in this form (V34)
    }

    /** A critical DSS alert the doctor confirmed before saving, with the optional reason (kept in dss_alert_log). */
    public record AlertAcknowledgement(@NotBlank @Size(max = 20) String ruleCode, @Size(max = 100) String subject,
                                       @Size(max = 500) String reason) {
    }

    public record PrescriptionDto(Long id, Long medicationId, String medicationName, int quantity, String dose,
                                  String frequency, Integer durationDays) {
    }

    public record EncounterDto(
            Long id, Long patientId, Long doctorId, LocalDateTime visitDateTime, String classification,
            String complaint, String history, String examination, String diagnosis, String diagnosisStatus,
            String treatment, String instructions, String notes, VitalSignsDto vitalSigns,
            List<String> vitalSignWarnings, List<PrescriptionDto> prescriptions,
            Long fromFollowUpId, Long plannedFollowUpId, List<String> warnings,
            String pregnancyStatus, Integer gestationWeeks) {
    }

    /**
     * The guest portal's report of a completed visit (GET /api/patients/me/visit-reports). Only what the patient needs:
     * the diagnosis once the doctor confirmed it, the prescribed medicines, the doctor's instructions and the follow-up.
     * History, examination, vital signs and internal notes are not shown.
     */
    public record VisitReport(Long id, LocalDateTime visitDateTime, String diagnosis, boolean diagnosisFinal, String treatment,
                              String instructions, List<PrescriptionDto> prescriptions, LocalDate followUpDate,
                              String followUpTime, String followUpReason) {
    }
}
