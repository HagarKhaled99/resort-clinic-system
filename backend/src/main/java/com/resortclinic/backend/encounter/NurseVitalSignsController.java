package com.resortclinic.backend.encounter;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.resortclinic.backend.patient.PatientService;
import com.resortclinic.backend.user.CurrentUserService;
import com.resortclinic.backend.user.User;
import com.resortclinic.backend.user.UserRepository;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;

/**
 * Optional step before the doctor's visit: the nurse records objective vital signs (V34).
 *  - POST only for the nurse; the answer is the measurement as entered – no score, no severity, no advice.
 *  - GET for the doctor (and the nurse, to see what is waiting): the recordings not yet confirmed in a visit
 *    (last 12 hours). The doctor's visit form loads them for review; saving the visit confirms them.
 */
@RestController
public class NurseVitalSignsController {

    /** A recording older than this is not offered to the doctor any more (a new measurement is needed). */
    static final int OPEN_HOURS = 12;

    private final NurseVitalSignsRepository recordings;
    private final PatientService patients;
    private final CurrentUserService currentUser;
    private final UserRepository users;

    public NurseVitalSignsController(NurseVitalSignsRepository recordings, PatientService patients,
                                     CurrentUserService currentUser, UserRepository users) {
        this.recordings = recordings;
        this.patients = patients;
        this.currentUser = currentUser;
        this.users = users;
    }

    public record RecordRequest(
            @Min(50) @Max(260) Integer systolic,
            @Min(30) @Max(160) Integer diastolic,
            @Min(20) @Max(250) Integer pulse,
            @DecimalMin("30.0") @DecimalMax("44.0") BigDecimal temperature,
            @Min(5) @Max(60) Integer respiratoryRate,
            @Min(50) @Max(100) Integer spo2,
            Boolean onOxygen,
            @Pattern(regexp = "(?i)[ACVPU]", message = "Consciousness must be A, C, V, P or U") String consciousness,
            @DecimalMin("1.0") @DecimalMax("300.0") BigDecimal weight) {

        @AssertTrue(message = EncounterDtos.PRESSURE_ORDER)
        public boolean isPressureInOrder() {
            return EncounterDtos.pressureInOrder(systolic, diastolic);
        }

        boolean isEmpty() {
            return systolic == null && diastolic == null && pulse == null && temperature == null && respiratoryRate == null
                    && spo2 == null && onOxygen == null && (consciousness == null || consciousness.isBlank()) && weight == null;
        }
    }

    /** The measurement as recorded, who recorded it and when – nothing interpreted. */
    public record Recording(Long id, Long patientId, LocalDateTime recordedAt, String recordedBy, Integer systolic,
                            Integer diastolic, Integer pulse, BigDecimal temperature, Integer respiratoryRate, Integer spo2,
                            Boolean onOxygen, String consciousness, BigDecimal weight, Long encounterId) {
    }

    @PostMapping("/api/patients/{patientId}/vital-signs")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('NURSE')")
    public Recording record(@PathVariable Long patientId, @Valid @RequestBody RecordRequest r,
                            @AuthenticationPrincipal Jwt jwt) {
        patients.get(patientId); // 404 for an unknown patient
        if (r.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter at least one measurement.");
        }
        User nurse = currentUser.require(jwt);
        NurseVitalSigns saved = recordings.save(new NurseVitalSigns(patientId, nurse.getId(), LocalDateTime.now(),
                r.systolic(), r.diastolic(), r.pulse(), r.temperature(), r.respiratoryRate(), r.spo2(), r.onOxygen(),
                r.consciousness(), r.weight()));
        return toRecording(saved);
    }

    @GetMapping("/api/patients/{patientId}/vital-signs/open")
    @PreAuthorize("hasAnyRole('DOCTOR','NURSE')")
    public List<Recording> open(@PathVariable Long patientId) {
        return recordings.findByPatientIdAndEncounterIdIsNullAndRecordedAtAfterOrderByRecordedAtDesc(patientId,
                LocalDateTime.now().minusHours(OPEN_HOURS)).stream().map(this::toRecording).toList();
    }

    private Recording toRecording(NurseVitalSigns v) {
        String by = users.findById(v.getRecordedBy()).map(User::getFullName).orElse("Nurse");
        return new Recording(v.getId(), v.getPatientId(), v.getRecordedAt(), by, v.getSystolic(), v.getDiastolic(),
                v.getPulse(), v.getTemperature(), v.getRespiratoryRate(), v.getSpo2(), v.getOnOxygen(),
                v.getConsciousness(), v.getWeight(), v.getEncounterId());
    }
}
