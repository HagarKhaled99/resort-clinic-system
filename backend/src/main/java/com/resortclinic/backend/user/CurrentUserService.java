package com.resortclinic.backend.user;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.server.ResponseStatusException;

import com.resortclinic.backend.portal.PortalGuestService;
import com.resortclinic.backend.portal.PortalGuestService.PortalPerson;
import com.resortclinic.backend.portal.PortalIdentityService;

/**
 * Finds the logged-in user from the JWT token.
 * Every module uses this, e.g. to store "reported_by" or "user_id".
 *
 * Usage in a controller:  public X create(@AuthenticationPrincipal Jwt jwt) { User me = currentUser.require(jwt); }
 *
 * Patients: a portal login belongs to a hotel room (shared by everybody in it, V20) or to one resort employee. Which
 * clinic patients stand behind it is the clinic's own note (portal.PatientStay). READING always needs the person's own PIN
 * (X-Identity-Token): the hotel can reset a login's password, so the login alone never opens medical information.
 * A change (booking, intake form) is made for the person chosen in the portal – header X-Patient-Id.
 */
@Service
public class CurrentUserService {

    /** The room portal sends the patient id of the person it acts for (a parent booking for a child, for example). */
    public static final String ACTING_PATIENT_HEADER = "X-Patient-Id";

    private final UserRepository users;
    private final PortalGuestService guests;
    private final PortalIdentityService identity;

    public CurrentUserService(UserRepository users, PortalGuestService guests, PortalIdentityService identity) {
        this.users = users;
        this.guests = guests;
        this.identity = identity;
    }

    public User require(Jwt jwt) {
        if (jwt == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        // G2: the 30-minute identity token (same signing key) only proves who is reading – it is never a login
        if (PortalIdentityService.ISSUER.equals(jwt.getClaimAsString("iss"))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Not a login token.");
        }
        User user = users.findByUsername(jwt.getSubject())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Unknown user."));
        if (!user.isRoomAccount() && !user.isActive()) {   // G4: a token issued before the deactivation stops working
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "This account was deactivated.");
        }
        return user;
    }

    /** The patient records this request may READ: the person who entered their PIN and the children in their care. */
    public List<Long> myPatientIds(Jwt jwt) {
        return identity.readablePatientIds(requirePatientAccount(jwt), header(PortalIdentityService.IDENTITY_HEADER));
    }

    /**
     * A change that writes to the person's record or plans for them (booking, intake form). In a login shared by several
     * people a change for an ADULT needs that adult's own PIN; a child can be acted for by the family in the room.
     */
    public Long requirePatientIdForChange(Jwt jwt) {
        PortalPerson person = acting(jwt);
        if (!person.child() && guests.people(require(jwt)).size() > 1 && !myPatientIds(jwt).contains(person.patientId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Enter this person's personal PIN first – changes for another adult need their PIN.");
        }
        return person.patientId();
    }

    /** Reading one person's record: they must be readable with the X-Identity-Token. */
    public Long viewingPatientId(Jwt jwt) {
        Long id = acting(jwt).patientId();
        if (!myPatientIds(jwt).contains(id)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Enter your personal PIN to see this information.");
        }
        return id;
    }

    /**
     * Who reports an emergency from a portal login. Never refused: guestRef or X-Patient-Id names the person; if nobody was
     * chosen in a shared room, null – the report goes out under the login's name.
     */
    public PortalPerson emergencyReporter(User account, String guestRef) {
        List<PortalPerson> people = guests.people(account);
        String acting = header(ACTING_PATIENT_HEADER);
        return people.stream().filter(p -> p.ref().equals(guestRef)).findFirst()
                .or(() -> people.stream().filter(p -> acting != null && acting.trim().equals(String.valueOf(p.patientId()))).findFirst())
                .orElse(people.size() == 1 ? people.get(0) : null);
    }

    /** The registered person this request is about: X-Patient-Id, or the only person behind the login. */
    private PortalPerson acting(Jwt jwt) {
        List<PortalPerson> people = guests.people(requirePatientAccount(jwt));
        if (people.isEmpty()) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Nobody is checked in to this room.");
        String chosen = header(ACTING_PATIENT_HEADER);
        PortalPerson person;
        if (chosen != null) {
            person = people.stream().filter(p -> chosen.trim().equals(String.valueOf(p.patientId()))).findFirst()
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "This person is not checked in to your room."));
        } else if (people.size() == 1) {
            person = people.get(0);
        } else {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose who this is for – several guests share this room.");
        }
        if (person.patientId() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Register at the clinic first.");
        }
        return person;
    }

    private User requirePatientAccount(Jwt jwt) {
        User user = require(jwt);
        if (user.getRole() != Role.PATIENT) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This is not a patient account.");
        return user;
    }

    private static String header(String name) {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            String value = attributes.getRequest().getHeader(name);
            return value == null || value.isBlank() ? null : value;
        }
        return null;
    }
}
