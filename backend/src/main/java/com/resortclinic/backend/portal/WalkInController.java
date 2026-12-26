package com.resortclinic.backend.portal;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.resortclinic.backend.portal.PortalGuestService.PortalAccess;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;

/**
 * The clinic desk (doctor and nurse):
 *   GET  /api/rooms/{roomId}/guests          a walk-in: who is in this room – name and room number, nothing else
 *   POST /api/patients/{id}/room-link        {"ref":"…"} this patient is that guest (so the portal opens their record)
 *   GET  /api/patients/{id}/portal-access    can the patient open the portal now?
 *   POST /api/patients/{id}/pin-code         one-time code for a new PIN, after checking the passport / ID (shown once)
 */
@RestController
@PreAuthorize("hasAnyRole('DOCTOR','NURSE')")
public class WalkInController {

    public record WalkInGuest(String ref, String name, String room, Long patientId) {
    }

    public record RoomLink(@NotBlank String ref) {
    }

    public record PinCode(String code) {
    }

    private final PortalGuestService guests;
    private final PortalIdentityService identity;

    public WalkInController(PortalGuestService guests, PortalIdentityService identity) {
        this.guests = guests;
        this.identity = identity;
    }

    @GetMapping("/api/rooms/{roomId}/guests")
    public List<WalkInGuest> guestsOf(@PathVariable String roomId) {
        return guests.peopleInRoom(roomId).stream().map(g -> new WalkInGuest(g.ref(), g.name(), g.room(), g.patientId())).toList();
    }

    @PostMapping("/api/patients/{id}/room-link")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void link(@PathVariable Long id, @Valid @RequestBody RoomLink r) {
        guests.link(id, r.ref());
    }

    @GetMapping("/api/patients/{id}/portal-access")
    public PortalAccess access(@PathVariable Long id) {
        return guests.access(id);
    }

    @PostMapping("/api/patients/{id}/pin-code")
    public PinCode pinCode(@PathVariable Long id) {
        return new PinCode(identity.codeFromClinic(id));
    }
}
