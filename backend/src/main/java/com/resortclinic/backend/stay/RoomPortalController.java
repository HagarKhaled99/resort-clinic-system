package com.resortclinic.backend.stay;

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
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.resortclinic.backend.patient.PatientDto;
import com.resortclinic.backend.stay.RoomGuestService.RoomGuestDto;
import com.resortclinic.backend.user.CurrentUserService;
import com.resortclinic.backend.user.User;

/**
 * The room portal (owner: Hagar; V20). One room login is shared by everybody in the room:
 *   GET  /api/room/guests                    who is in my room (main guest first; children with their parent)
 *   POST /api/room/guests/{stayId}/clinic    this person uses the clinic now (books, sends the intake form, reports an
 *                                            emergency) – their patient record is made, or the known one linked
 *   POST /api/room/guests/{stayId}/identity        G2: this person enters their own PIN → 30-minute identity token
 *   POST /api/room/guests/{stayId}/identity/setup  G2: first time – reception's one-time setup code + date of birth +
 *                                                  passport / ID (or phone) + new PIN
 * After that the portal sends X-Patient-Id with a change, and X-Identity-Token when it reads (see CurrentUserService).
 */
@RestController
@RequestMapping("/api/room/guests")
@PreAuthorize("hasRole('PATIENT')")
public class RoomPortalController {

    public record PinRequest(String pin) {
    }

    public record PinSetupRequest(String setupCode, LocalDate dateOfBirth, String document, String pin) {
    }

    private final RoomGuestService roomGuests;
    private final CurrentUserService currentUser;
    private final RoomIdentityService identity;

    public RoomPortalController(RoomGuestService roomGuests, CurrentUserService currentUser, RoomIdentityService identity) {
        this.roomGuests = roomGuests;
        this.currentUser = currentUser;
        this.identity = identity;
    }

    @PostMapping("/{stayId}/identity")
    public RoomIdentityService.Verified verify(@AuthenticationPrincipal Jwt jwt, @PathVariable Long stayId,
                                               @RequestBody PinRequest r) {
        return identity.verify(myRoom(jwt), stayId, r.pin());
    }

    @PostMapping("/{stayId}/identity/setup")
    public RoomIdentityService.Verified setUp(@AuthenticationPrincipal Jwt jwt, @PathVariable Long stayId,
                                              @RequestBody PinSetupRequest r) {
        return identity.setUp(myRoom(jwt), stayId, r.setupCode(), r.dateOfBirth(), r.document(), r.pin());
    }

    @GetMapping
    @Transactional(readOnly = true)
    public List<RoomGuestDto> mine(@AuthenticationPrincipal Jwt jwt) {
        return roomGuests.guestsForPortal(myRoom(jwt));
    }

    @PostMapping("/{stayId}/clinic")
    @Transactional
    public PatientDto useClinic(@AuthenticationPrincipal Jwt jwt, @PathVariable Long stayId) {
        return PatientDto.from(roomGuests.useClinic(myRoom(jwt), stayId));
    }

    private User myRoom(Jwt jwt) {
        User me = currentUser.require(jwt);
        if (!me.isRoomAccount()) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This is not a room login.");
        return me;
    }
}
