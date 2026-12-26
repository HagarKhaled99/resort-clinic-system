package com.resortclinic.backend.emergency;

import java.util.EnumSet;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.resortclinic.backend.emergency.EmergencyDtos.AlertDto;
import com.resortclinic.backend.emergency.EmergencyDtos.DeclineRequest;
import com.resortclinic.backend.emergency.EmergencyDtos.ReportRequest;
import com.resortclinic.backend.emergency.EmergencyDtos.TrackingDto;
import com.resortclinic.backend.portal.PortalGuestService.PortalPerson;
import com.resortclinic.backend.user.CurrentUserService;
import com.resortclinic.backend.user.Role;
import com.resortclinic.backend.user.User;

import jakarta.validation.Valid;

/**
 * Emergency alerts.
 *   POST  /api/emergencies                 nurse or patient – straight to the doctor
 *   POST  /api/emergencies/public          no login: the login-page button (guest) – straight to the doctor
 *   GET   /api/emergencies/public/{key}    status of one report for whoever sent it (random key from the answer)
 *   PATCH /api/emergencies/{id}/decline    doctor only: {"advice": "..."} – not an emergency, what to do instead
 *   GET   /api/emergencies/mine            patient: the reports of everybody in the room, with status and answer
 *   GET   /api/emergencies                 doctor + nurse: all, newest first
 *   GET   /api/emergencies/active          doctor + nurse: not completed (doctor's banner)
 *   PATCH /api/emergencies/{id}/advance    doctor only: next status
 * Clinical feedback (Dec 2026): the nurse does not approve or decline reports – the doctor decides.
 * The doctor never reports – he receives. There is no DELETE: reports are only completed or declined.
 */
@RestController
@RequestMapping("/api/emergencies")
public class EmergencyController {

    private static final EnumSet<EmergencyAlert.Status> ACTIVE = EnumSet.of(
            EmergencyAlert.Status.PENDING_REVIEW, EmergencyAlert.Status.SENT, EmergencyAlert.Status.ACKNOWLEDGED, EmergencyAlert.Status.ON_THE_WAY);

    private final EmergencyAlertRepository alerts;
    private final CurrentUserService currentUser;

    private final com.resortclinic.backend.push.PushService push;

    public EmergencyController(EmergencyAlertRepository alerts, CurrentUserService currentUser,
                               com.resortclinic.backend.push.PushService push) {
        this.push = push;
        this.alerts = alerts;
        this.currentUser = currentUser;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('NURSE','PATIENT')")
    public AlertDto report(@Valid @RequestBody ReportRequest r, @AuthenticationPrincipal Jwt jwt) {
        User me = currentUser.require(jwt);
        EmergencyAlert.ReporterRole role = EmergencyAlert.ReporterRole.valueOf(me.getRole().name());
        Long patientId = null;
        String name = me.getFullName();
        if (me.getRole() == Role.PATIENT) {
            // Never refused: somebody who is not registered at the clinic yet reports with the name and the room only, and
            // if nobody was chosen in a shared room the report goes out under the login's name.
            PortalPerson person = currentUser.emergencyReporter(me, r.guestRef());
            if (person != null) {
                patientId = person.patientId();
                name = person.name();
            }
        }
        return save(r, me.getId(), role, patientId, name);
    }

    @PostMapping("/public")
    @ResponseStatus(HttpStatus.CREATED)
    public AlertDto reportAsGuest(@Valid @RequestBody ReportRequest r) {
        return save(r, null, EmergencyAlert.ReporterRole.GUEST, null, "Guest");
    }

    /** Follow one report without a clinic record: the random key was given to the reporter only. No names, no photo. */
    @GetMapping("/public/{trackingKey}")
    public TrackingDto track(@PathVariable String trackingKey) {
        return alerts.findByTrackingKey(trackingKey).map(TrackingDto::from)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "This report was not found."));
    }

    private AlertDto save(ReportRequest r, Long userId, EmergencyAlert.ReporterRole role, Long patientId, String name) {
        EmergencyAlert alert = new EmergencyAlert(r.type().trim(), r.location().trim(), r.description(), r.phone(), r.photo(),
                userId, role, patientId, name);
        if (r.hasPosition()) {
            alert.at(r.latitude(), r.longitude(), r.accuracy(), r.address(), r.locationSource() == null ? "MAP" : r.locationSource());
        }
        return ring(AlertDto.created(alerts.save(alert)));
    }

    /** A new emergency rings the doctor's phone (push notification, also when locked). Never delays the report. */
    private AlertDto ring(AlertDto alert) {
        push.notifyDoctors("🚨 Emergency: " + alert.type(), alert.location() + (alert.reportedBy() == null ? "" : " – " + alert.reportedBy()),
                "/emergency");
        return alert;
    }

    @PatchMapping("/{id}/decline")
    @PreAuthorize("hasRole('DOCTOR')")
    @Transactional
    public AlertDto decline(@PathVariable Long id, @Valid @RequestBody DeclineRequest r, @AuthenticationPrincipal Jwt jwt) {
        EmergencyAlert alert = find(id);
        alert.decline(currentUser.require(jwt).getId(), r.advice());
        return AlertDto.from(alerts.save(alert));
    }

    @GetMapping("/mine")
    @PreAuthorize("hasRole('PATIENT')")
    public List<AlertDto> mine(@AuthenticationPrincipal Jwt jwt) {
        List<Long> mine = currentUser.myPatientIds(jwt); // everybody in the room who has used the clinic
        return mine.isEmpty() ? List.of()
                : alerts.findByReporterPatientIdInOrderByCreatedAtDesc(mine).stream().map(AlertDto::from).toList();
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('DOCTOR','NURSE')")
    public List<AlertDto> all() {
        return alerts.findAllByOrderByCreatedAtDesc().stream().map(AlertDto::from).toList();
    }

    @GetMapping("/active")
    @PreAuthorize("hasAnyRole('DOCTOR','NURSE')")
    public List<AlertDto> active() {
        return alerts.findByStatusInOrderByCreatedAtDesc(ACTIVE).stream().map(AlertDto::from).toList();
    }

    @PatchMapping("/{id}/advance")
    @PreAuthorize("hasRole('DOCTOR')")
    @Transactional
    public AlertDto advance(@PathVariable Long id, @AuthenticationPrincipal Jwt jwt) {
        EmergencyAlert alert = find(id);
        alert.advance(currentUser.require(jwt).getId());
        return AlertDto.from(alerts.save(alert));
    }

    private EmergencyAlert find(Long id) {
        return alerts.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Emergency " + id + " not found."));
    }
}
