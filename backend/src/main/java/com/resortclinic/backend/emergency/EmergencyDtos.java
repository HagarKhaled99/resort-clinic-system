package com.resortclinic.backend.emergency;

import java.time.LocalDateTime;

import com.fasterxml.jackson.annotation.JsonInclude;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public final class EmergencyDtos {

    private EmergencyDtos() {
    }

    /**
     * Body of POST /api/emergencies and POST /api/emergencies/public. Type and location are mandatory.
     * Patients and guests may add a photo of the incident (an image data URL, about 1 MB at most); it is optional,
     * so a report is never held up (chest pain or low blood sugar has nothing to photograph).
     */
    public record ReportRequest(
            @NotBlank @Size(max = 60) String type,
            @NotBlank @Size(max = 150) String location,
            @Size(max = 500) String description,
            @Size(max = 30) String phone,
            @Size(max = 1_000_000, message = "The photo is too large.")
            @Pattern(regexp = "data:image/(jpeg|png|webp|gif);base64,[A-Za-z0-9+/=]+", message = "The photo must be a JPEG, PNG, WebP or GIF image.")
            String photo,
            @DecimalMin("-90") @DecimalMax("90") Double latitude,
            @DecimalMin("-180") @DecimalMax("180") Double longitude,
            @PositiveOrZero Double accuracy,
            @Size(max = 300) String address,
            @Pattern(regexp = "DEVICE|MAP|MANUAL") String locationSource,
            @Size(max = 40) String guestRef) {

        /** Half a position is no position. */
        boolean hasPosition() {
            return latitude != null && longitude != null;
        }
    }

    /** Body of PATCH /api/emergencies/{id}/decline: what the patient should do instead. */
    public record DeclineRequest(@NotBlank(message = "Write what the patient should do.") @Size(max = 500) String advice) {
    }

    public record AlertDto(Long id, String type, String location, String description, String phone, String photo,
                           String reporterRole, boolean reportedByPatient, String reportedBy, Long reporterPatientId,
                           String status, String doctorAdvice,
                           LocalDateTime createdAt, LocalDateTime declinedAt, LocalDateTime acknowledgedAt,
                           LocalDateTime onTheWayAt, LocalDateTime completedAt,
                           Double latitude, Double longitude, Double accuracy, String address, String locationSource,
                           @JsonInclude(JsonInclude.Include.NON_NULL) String trackingKey) {

        /** The answer to the reporter: only here the key to follow the report is included. */
        public static AlertDto created(EmergencyAlert a) {
            return build(a, a.getTrackingKey());
        }

        public static AlertDto from(EmergencyAlert a) {
            return build(a, null);
        }

        private static AlertDto build(EmergencyAlert a, String trackingKey) {
            boolean byPatient = a.getReporterRole() == EmergencyAlert.ReporterRole.PATIENT
                    || a.getReporterRole() == EmergencyAlert.ReporterRole.GUEST;
            return new AlertDto(a.getId(), a.getType(), a.getLocation(), a.getDescription(), a.getPhone(), a.getPhoto(),
                    a.getReporterRole().name(), byPatient, a.getReporterName(), a.getReporterPatientId(),
                    a.getStatus().name(), a.getDoctorAdvice(),
                    a.getCreatedAt(), a.getDeclinedAt(), a.getAcknowledgedAt(), a.getOnTheWayAt(), a.getCompletedAt(),
                    a.getLatitude(), a.getLongitude(), a.getLocationAccuracy(), a.getLocationAddress(), a.getLocationSource(),
                    trackingKey);
        }
    }

    /** What somebody without a clinic record sees about their own report: progress and the doctor's answer, no names. */
    public record TrackingDto(String type, String location, String status, String doctorAdvice, LocalDateTime createdAt,
                              LocalDateTime declinedAt, LocalDateTime acknowledgedAt, LocalDateTime onTheWayAt,
                              LocalDateTime completedAt) {

        static TrackingDto from(EmergencyAlert a) {
            return new TrackingDto(a.getType(), a.getLocation(), a.getStatus().name(), a.getDoctorAdvice(), a.getCreatedAt(),
                    a.getDeclinedAt(), a.getAcknowledgedAt(), a.getOnTheWayAt(), a.getCompletedAt());
        }
    }
}
