package com.resortclinic.backend.user;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.server.ResponseStatusException;

import com.resortclinic.backend.stay.GuestStay;
import com.resortclinic.backend.stay.RoomGuestService;
import com.resortclinic.backend.stay.RoomIdentityService;
import com.resortclinic.backend.stay.StayService;

/**
 * Finds the logged-in user from the JWT token.
 * Every module uses this, e.g. to store "reported_by" or "user_id".
 *
 * Usage in a controller:  public X create(@AuthenticationPrincipal Jwt jwt) { User me = currentUser.require(jwt); }
 *
 * Patients: a resort employee's phone account belongs to one patient record. A ROOM login is shared by everybody in the
 * room (V20): reading ("my appointments", "my reports") covers all of them, and a change (booking, intake form,
 * emergency) is made for the person chosen in the portal – sent in the header X-Patient-Id.
 */
@Service
public class CurrentUserService {

    /** The room portal sends the patient id of the person it acts for (a parent booking for a child, for example). */
    public static final String ACTING_PATIENT_HEADER = "X-Patient-Id";

    private final UserRepository users;
    private final RoomGuestService roomGuests;
    private final StayService stays;
    private final RoomIdentityService identity;

    public CurrentUserService(UserRepository users, RoomGuestService roomGuests, StayService stays,
                              RoomIdentityService identity) {
        this.users = users;
        this.roomGuests = roomGuests;
        this.stays = stays;
        this.identity = identity;
    }

    public User require(Jwt jwt) {
        if (jwt == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        // G2: the 30-minute identity token (same signing key) only proves who is reading inside a room – it is never a login
        if (RoomIdentityService.ISSUER.equals(jwt.getClaimAsString("iss"))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Not a login token.");
        }
        User user = users.findByUsername(jwt.getSubject())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Unknown user."));
        if (!user.isRoomAccount() && !user.isActive()) {   // G4: a token issued before the deactivation stops working
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "This account was deactivated.");
        }
        return user;
    }

    /**
     * PATIENT users: the patient records this request may READ. A room login (G2): only the person who proved who they
     * are with their own PIN (header X-Identity-Token), plus the children they are responsible for – never another
     * adult in the room. Without a valid identity token: nothing.
     */
    public List<Long> myPatientIds(Jwt jwt) {
        User user = requirePatientAccount(jwt);
        if (user.isRoomAccount()) {
            List<Long> inRoom = roomGuests.patientIds(user);
            return identity.readablePatientIds(user, header(RoomIdentityService.IDENTITY_HEADER)).stream()
                    .filter(inRoom::contains).toList();
        }
        return user.getPatientId() == null ? List.of() : List.of(user.getPatientId());
    }

    /**
     * PATIENT users: the patient a change is made for. Room login: the person in header X-Patient-Id (must be in this
     * room); without it the only person in the room – who becomes a clinic patient now if they were not one yet.
     */
    public Long requirePatientId(Jwt jwt) {
        return actingPatientId(jwt, true);
    }

    /**
     * G2: a change that writes to the person's record or plans for them (booking, intake form). In a room shared by
     * several people, a change for an ADULT needs that adult's identity token (their own PIN); a child can be acted for
     * by anybody in the room (the family). Emergency reports use requirePatientId and are never refused.
     */
    public Long requirePatientIdForChange(Jwt jwt) {
        Long id = actingPatientId(jwt, true);
        User user = require(jwt);
        if (!user.isRoomAccount()) return id;
        List<GuestStay> inRoom = stays.inRoom(user);
        boolean adult = inRoom.stream().anyMatch(s -> id.equals(s.getPatientId()) && !s.isChild());
        if (inRoom.size() > 1 && adult && !myPatientIds(jwt).contains(id)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Enter this person's personal PIN first – changes for another adult need their PIN.");
        }
        return id;
    }

    /**
     * Like requirePatientId, but only LOOKS: a room guest who has not used the clinic yet is not made a patient (404).
     * Reading needs the identity of the reader (G2): the person must be readable with the X-Identity-Token.
     */
    public Long viewingPatientId(Jwt jwt) {
        Long id = actingPatientId(jwt, false);
        User user = require(jwt);
        if (user.isRoomAccount() && !myPatientIds(jwt).contains(id)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Enter your personal PIN to see this information.");
        }
        return id;
    }

    private Long actingPatientId(Jwt jwt, boolean useClinic) {
        User user = requirePatientAccount(jwt);
        if (!user.isRoomAccount()) {
            if (user.getPatientId() == null) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This is not a patient account.");
            return user.getPatientId();
        }
        String header = actingPatientHeader();
        if (header != null) {
            Long chosen;
            try {
                chosen = Long.valueOf(header.trim());
            } catch (NumberFormatException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid " + ACTING_PATIENT_HEADER + ".");
            }
            if (!roomGuests.patientIds(user).contains(chosen)) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This person is not checked in to your room.");
            }
            return chosen;
        }
        List<GuestStay> inRoom = stays.inRoom(user);
        if (inRoom.isEmpty() || !user.canLogIn(java.time.LocalDate.now())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Nobody is checked in to this room.");
        }
        if (inRoom.size() == 1) {
            GuestStay only = inRoom.get(0);
            if (useClinic) return roomGuests.useClinic(user, only.getId()).getId();
            if (only.getPatientId() != null) return only.getPatientId();
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Not a clinic patient yet.");
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose who this is for – several guests share this room.");
    }

    private User requirePatientAccount(Jwt jwt) {
        User user = require(jwt);
        if (user.getRole() != Role.PATIENT) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This is not a patient account.");
        return user;
    }

    private static String actingPatientHeader() {
        return header(ACTING_PATIENT_HEADER);
    }

    private static String header(String name) {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            String value = attributes.getRequest().getHeader(name);
            return value == null || value.isBlank() ? null : value;
        }
        return null;
    }
}
