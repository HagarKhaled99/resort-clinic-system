package com.resortclinic.backend.patient;

import java.util.List;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.resortclinic.backend.user.CurrentUserService;

import jakarta.validation.Valid;

/**
 * Patient records. Doctor and nurse: everything. Patient: only their own record (/me).
 *   GET  /api/patients?q=anna     search by name, room or nationality
 *   GET  /api/patients/{id}
 *   POST /api/patients            register a patient
 *   PUT  /api/patients/{id}       edit a patient
 *   GET  /api/patients/hidden     records added by mistake; POST /{id}/hide (with a reason) and /{id}/restore
 *   GET  /api/patients/me         (PATIENT) own record (room login: the person chosen in the portal, X-Patient-Id)
 *   GET  /api/patients/mine       (PATIENT) the records of everybody in the room who has used the clinic
 */
@RestController
@RequestMapping("/api/patients")
public class PatientController {

    private final PatientService service;
    private final CurrentUserService currentUser;
    private final PatientIdentityService identity;

    public PatientController(PatientService service, CurrentUserService currentUser, PatientIdentityService identity) {
        this.service = service;
        this.currentUser = currentUser;
        this.identity = identity;
    }

    /** 409 with the records that may be the same person (G1): the nurse opens one of them or confirms a new person. */
    public static class PossibleDuplicateException extends RuntimeException {
        private final transient List<PatientIdentityService.Candidate> candidates;

        public PossibleDuplicateException(List<PatientIdentityService.Candidate> candidates) {
            super("This person may already be registered. Open the existing record, or confirm that this is a different person.");
            this.candidates = candidates;
        }

        public List<PatientIdentityService.Candidate> candidates() {
            return candidates;
        }
    }

    @ExceptionHandler(PossibleDuplicateException.class)
    public ResponseEntity<Map<String, Object>> possibleDuplicate(PossibleDuplicateException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("status", 409, "error", "POSSIBLE_DUPLICATE",
                "message", e.getMessage(), "candidates", e.candidates()));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('DOCTOR','NURSE')")
    public List<PatientDto> search(@RequestParam(required = false) String q) {
        return service.search(q).stream().map(PatientDto::from).toList();
    }

    @GetMapping("/me")
    @PreAuthorize("hasRole('PATIENT')")
    public PatientDto me(@AuthenticationPrincipal Jwt jwt) {
        return PatientDto.from(service.get(currentUser.viewingPatientId(jwt)));
    }

    @GetMapping("/mine")
    @PreAuthorize("hasRole('PATIENT')")
    public List<PatientDto> mine(@AuthenticationPrincipal Jwt jwt) {
        return currentUser.myPatientIds(jwt).stream().map(service::get).map(PatientDto::from).toList();
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('DOCTOR','NURSE')")
    public PatientDto get(@PathVariable Long id) {
        return PatientDto.from(service.get(id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('DOCTOR','NURSE')")
    public PatientDto create(@Valid @RequestBody PatientRequest request,
                             @RequestParam(defaultValue = "false") boolean confirmNewPerson,
                             @AuthenticationPrincipal Jwt jwt) {
        service.check(request, null); // impossible dates first, then "is this person already registered?"
        List<PatientIdentityService.Candidate> candidates = identity.candidates(request.fullName(), request.dateOfBirth(),
                request.phone(), request.passportNumber(), null);
        if (!candidates.isEmpty() && !confirmNewPerson) throw new PossibleDuplicateException(candidates);
        Patient created = service.create(request);
        if (!candidates.isEmpty()) {
            identity.recordDifferent(created.getId(), candidates, "CLINIC_REGISTRATION", currentUser.require(jwt).getId());
        }
        return PatientDto.from(created);
    }

    /** Possible duplicates made by the room portal or the hotel (G1): OPEN ones wait for a nurse or the doctor. */
    @GetMapping("/identity-reviews")
    @PreAuthorize("hasAnyRole('DOCTOR','NURSE')")
    public List<PatientIdentityService.Review> identityReviews(@RequestParam(required = false) String status) {
        return identity.reviews(status);
    }

    public record IdentityDecision(@jakarta.validation.constraints.NotBlank String decision,
                                   @jakarta.validation.constraints.Size(max = 300) String note) {
    }

    @PostMapping("/identity-reviews/{reviewId}")
    @PreAuthorize("hasAnyRole('DOCTOR','NURSE')")
    public PatientIdentityService.Review decide(@PathVariable Long reviewId, @Valid @RequestBody IdentityDecision d,
                                                @AuthenticationPrincipal Jwt jwt) {
        return identity.decide(reviewId, d.decision(), d.note(), currentUser.require(jwt).getId());
    }

    public record HideRequest(@jakarta.validation.constraints.NotBlank(message = "Write why this record is hidden.")
                              @jakarta.validation.constraints.Size(max = 200) String reason) {
    }

    public record HiddenPatient(Long id, String fullName, String room, java.time.LocalDateTime hiddenAt, String reason) {
        static HiddenPatient from(Patient p) {
            return new HiddenPatient(p.getId(), p.getFullName(), p.getRoom(), p.getHiddenAt(), p.getHiddenReason());
        }
    }

    @GetMapping("/hidden")
    @PreAuthorize("hasAnyRole('DOCTOR','NURSE')")
    public List<HiddenPatient> hidden() {
        return service.hidden().stream().map(HiddenPatient::from).toList();
    }

    /** Added by mistake: leaves the lists, nothing is deleted. 409 when the record is already in use (e.g. it has a visit). */
    @PostMapping("/{id}/hide")
    @PreAuthorize("hasAnyRole('DOCTOR','NURSE')")
    public HiddenPatient hide(@PathVariable Long id, @Valid @RequestBody HideRequest r, @AuthenticationPrincipal Jwt jwt) {
        return HiddenPatient.from(service.hide(id, r.reason(), currentUser.require(jwt).getId()));
    }

    @PostMapping("/{id}/restore")
    @PreAuthorize("hasAnyRole('DOCTOR','NURSE')")
    public PatientDto restore(@PathVariable Long id) {
        return PatientDto.from(service.restore(id));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('DOCTOR','NURSE')")
    public PatientDto update(@PathVariable Long id, @Valid @RequestBody PatientRequest request) {
        return PatientDto.from(service.update(id, request));
    }
}
