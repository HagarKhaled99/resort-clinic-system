package com.resortclinic.backend.portal;

import java.time.LocalDate;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.resortclinic.backend.patient.Patient;
import com.resortclinic.backend.portal.PortalGuestService.PortalPerson;
import com.resortclinic.backend.portal.PortalGuestService.Registration;
import com.resortclinic.backend.portal.PortalIdentityService.Verified;
import com.resortclinic.backend.user.CurrentUserService;
import com.resortclinic.backend.user.User;

import jakarta.validation.Valid;

/**
 * The people behind a portal login – a hotel room, or one resort employee (owner: Hagar; V20, redesigned V38).
 *   GET  /api/room/guests                          who they are (name + room; no date of birth, no passport)
 *   POST /api/room/guests/{ref}/register           this person registers for care: their own details; then a code by e-mail, or a PIN at once
 *   POST /api/room/guests/{ref}/identity           the person enters their PIN -> 30-minute identity token
 *   POST /api/room/guests/{ref}/identity/setup     a new PIN with the clinic's one-time code + date of birth
 *   POST /api/room/guests/{ref}/identity/forgot    a one-time code to the e-mail address the clinic has
 */
@RestController
@RequestMapping("/api/room/guests")
@PreAuthorize("hasRole('PATIENT')")
public class PortalController {

    public record PinRequest(String pin) {
    }

    public record PinSetupRequest(String code, LocalDate dateOfBirth, String pin) {
    }

    public record ForgotPinRequest(LocalDate dateOfBirth) {
    }

    /** identity is null for a child (the guardian's own token reads the child's records) and while the e-mailed code is awaited. */
    public record Registered(Long patientId, Verified identity, boolean codeSent) {
    }

    public record Message(String message) {
    }

    private final PortalGuestService guests;
    private final PortalIdentityService identity;
    private final CurrentUserService currentUser;

    public PortalController(PortalGuestService guests, PortalIdentityService identity, CurrentUserService currentUser) {
        this.guests = guests;
        this.identity = identity;
        this.currentUser = currentUser;
    }

    @GetMapping
    public List<PortalPerson> mine(@AuthenticationPrincipal Jwt jwt) {
        return guests.people(currentUser.require(jwt));
    }

    @PostMapping("/{ref}/register")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Registered register(@AuthenticationPrincipal Jwt jwt, @PathVariable String ref, @Valid @RequestBody Registration r) {
        User me = currentUser.require(jwt);
        Patient patient = guests.register(me, ref, r, currentUser.myPatientIds(jwt));
        if (patient.getPortalPinHash() != null) return new Registered(patient.getId(), identity.issue(me, ref, patient), false);
        boolean child = patient.isChildOn(LocalDate.now());
        if (!child) identity.sendCode(patient); // refused by the mail service: nothing is saved, the person chooses a PIN instead
        return new Registered(patient.getId(), null, !child);
    }

    @PostMapping("/{ref}/identity")
    public Verified verify(@AuthenticationPrincipal Jwt jwt, @PathVariable String ref, @RequestBody PinRequest r) {
        return identity.verify(currentUser.require(jwt), ref, r.pin());
    }

    @PostMapping("/{ref}/identity/setup")
    public Verified setUp(@AuthenticationPrincipal Jwt jwt, @PathVariable String ref, @RequestBody PinSetupRequest r) {
        return identity.setUp(currentUser.require(jwt), ref, r.code(), r.dateOfBirth(), r.pin());
    }

    @PostMapping("/{ref}/identity/forgot")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public Message forgot(@AuthenticationPrincipal Jwt jwt, @PathVariable String ref, @RequestBody ForgotPinRequest r) {
        return new Message(identity.forgot(currentUser.require(jwt), ref, r.dateOfBirth()));
    }
}
