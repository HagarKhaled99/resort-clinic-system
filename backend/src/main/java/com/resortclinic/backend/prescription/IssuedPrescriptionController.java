package com.resortclinic.backend.prescription;

import java.util.List;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.resortclinic.backend.encounter.EncounterDtos.AlertAcknowledgement;
import com.resortclinic.backend.prescription.IssuedPrescriptionService.Issued;
import com.resortclinic.backend.prescription.IssuedPrescriptionService.PatientPrescription;
import com.resortclinic.backend.prescription.IssuedPrescriptionService.Preview;
import com.resortclinic.backend.user.CurrentUserService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Prescription documents. Doctor only:
 *   GET  /api/encounters/{id}/prescription            preview + last safety check + versions issued so far
 *   POST /api/encounters/{id}/prescription            issue (after the review)
 *   POST /api/issued-prescriptions/{id}/send          show it in the patient's portal
 *   GET  /api/issued-prescriptions/{id}/html | /pdf   read, print or download again
 *   GET  /api/patients/{id}/issued-prescriptions      every version of a patient
 *   GET / PUT /api/doctor/profile                     what is printed about the doctor and the clinic
 * Patient (own PIN, or the guardian's for a child), only what was sent:
 *   GET  /api/patients/me/prescriptions, …/{id}/html, …/{id}/pdf
 * The hotel and the nurse have no access.
 */
@RestController
public class IssuedPrescriptionController {

    public record IssueRequest(@NotNull Integer visitRevision, boolean confirmed, @Valid List<AlertAcknowledgement> acknowledgedAlerts,
                               @Size(max = 300) String reason) {
    }

    private final IssuedPrescriptionService service;
    private final DoctorProfileService profiles;
    private final CurrentUserService currentUser;

    public IssuedPrescriptionController(IssuedPrescriptionService service, DoctorProfileService profiles, CurrentUserService currentUser) {
        this.service = service;
        this.profiles = profiles;
        this.currentUser = currentUser;
    }

    @GetMapping("/api/encounters/{id}/prescription")
    @PreAuthorize("hasRole('DOCTOR')")
    public Preview preview(@PathVariable Long id, @AuthenticationPrincipal Jwt jwt) {
        return service.preview(id, currentUser.require(jwt).getId());
    }

    @PostMapping("/api/encounters/{id}/prescription")
    @PreAuthorize("hasRole('DOCTOR')")
    public Issued issue(@PathVariable Long id, @Valid @RequestBody IssueRequest r, @AuthenticationPrincipal Jwt jwt) {
        return service.issue(id, r.visitRevision(), r.confirmed(), r.acknowledgedAlerts(), r.reason(), currentUser.require(jwt).getId());
    }

    @PostMapping("/api/issued-prescriptions/{id}/send")
    @PreAuthorize("hasRole('DOCTOR')")
    public Issued send(@PathVariable Long id, @AuthenticationPrincipal Jwt jwt) {
        return service.send(id, currentUser.require(jwt).getId());
    }

    @GetMapping("/api/patients/{patientId}/issued-prescriptions")
    @PreAuthorize("hasRole('DOCTOR')")
    public List<Issued> forPatient(@PathVariable Long patientId) {
        return service.forPatient(patientId);
    }

    @GetMapping("/api/issued-prescriptions/{id}/html")
    @PreAuthorize("hasRole('DOCTOR')")
    public ResponseEntity<String> html(@PathVariable Long id) {
        return page(id);
    }

    @GetMapping("/api/issued-prescriptions/{id}/pdf")
    @PreAuthorize("hasRole('DOCTOR')")
    public ResponseEntity<byte[]> pdf(@PathVariable Long id) {
        return file(id);
    }

    @GetMapping("/api/doctor/profile")
    @PreAuthorize("hasRole('DOCTOR')")
    public DoctorProfileService.Profile profile(@AuthenticationPrincipal Jwt jwt) {
        return profiles.get(currentUser.require(jwt).getId());
    }

    @PutMapping("/api/doctor/profile")
    @PreAuthorize("hasRole('DOCTOR')")
    public DoctorProfileService.Profile changeProfile(@Valid @RequestBody DoctorProfileService.Change change, @AuthenticationPrincipal Jwt jwt) {
        return profiles.change(currentUser.require(jwt).getId(), change);
    }

    @GetMapping("/api/patients/me/prescriptions")
    @PreAuthorize("hasRole('PATIENT')")
    public List<PatientPrescription> mine(@AuthenticationPrincipal Jwt jwt) {
        return service.sentTo(currentUser.viewingPatientId(jwt));
    }

    @GetMapping("/api/patients/me/prescriptions/{id}/html")
    @PreAuthorize("hasRole('PATIENT')")
    public ResponseEntity<String> myHtml(@PathVariable Long id, @AuthenticationPrincipal Jwt jwt) {
        service.requireSentTo(id, currentUser.viewingPatientId(jwt));
        return page(id);
    }

    @GetMapping("/api/patients/me/prescriptions/{id}/pdf")
    @PreAuthorize("hasRole('PATIENT')")
    public ResponseEntity<byte[]> myPdf(@PathVariable Long id, @AuthenticationPrincipal Jwt jwt) {
        service.requireSentTo(id, currentUser.viewingPatientId(jwt));
        return file(id);
    }

    private ResponseEntity<String> page(Long id) {
        return ResponseEntity.ok().contentType(new MediaType("text", "html", java.nio.charset.StandardCharsets.UTF_8))
                .header(HttpHeaders.CACHE_CONTROL, "no-store").body(service.html(id));
    }

    private ResponseEntity<byte[]> file(Long id) {
        Issued i = service.get(id);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF).header(HttpHeaders.CACHE_CONTROL, "no-store")
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(i.number() + "-r" + i.revision() + ".pdf").build().toString()).body(service.pdf(id));
    }
}
