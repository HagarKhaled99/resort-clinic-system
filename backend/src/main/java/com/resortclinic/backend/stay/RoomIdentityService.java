package com.resortclinic.backend.stay;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.resortclinic.backend.patient.Patient;
import com.resortclinic.backend.patient.PatientRepository;
import com.resortclinic.backend.user.User;

/**
 * Individual identity inside a shared room login (gap G2, Flyway V27).
 *
 * The room login stays (one login per room, opened by the hotel). Before the portal shows anybody's medical information,
 * appointments or emergency reports, that person proves who they are with their OWN portal PIN. The answer is a short
 * identity token (30 minutes) that the portal sends in the header X-Identity-Token. It lets the person read:
 *   - their own records, and
 *   - the records of the children in the room they are the guardian of (a child without a guardian: the main guest).
 * An adult never reads another adult's records. Reporting an emergency, booking or sending the intake form for someone
 * in the room does NOT need the PIN (nothing is disclosed, and an emergency must never be blocked).
 *
 * First time: the PIN is set with the ONE-TIME setup code the reception handed this guest at check-in (after seeing their
 * passport / ID), plus the date of birth and the passport / ID number (or, for the no-passport exception, the phone
 * number). Another adult in the room does not have that code. A forgotten PIN or lost code: "Forgot PIN" request in
 * the existing Forgot-password workflow; the hotel reception approves it and a new single-use code goes by e-mail to the
 * guest's own phone (V30). The clinic staff do not manage PINs. Five wrong tries lock the person for 15 minutes
 * (kept in the database).
 * Changes made for another ADULT (booking, intake form) need that adult's identity token as well (CurrentUserService);
 * a child's guardian and emergency reports do not.
 */
@Service
public class RoomIdentityService {

    public static final String IDENTITY_HEADER = "X-Identity-Token";
    public static final String ISSUER = "resort-clinic-identity";
    private static final long MINUTES = 30;
    private static final int MAX_TRIES = 5;

    public record Verified(String token, long expiresInMinutes, Long patientId, List<Long> readablePatientIds) {
    }

    private final StayService stays;
    private final GuestStayRepository guestStays;
    private final RoomGuestService roomGuests;
    private final PatientRepository patients;
    private final PasswordEncoder passwordEncoder;
    private final JwtEncoder encoder;
    private final JwtDecoder decoder;

    public RoomIdentityService(StayService stays, GuestStayRepository guestStays, RoomGuestService roomGuests, PatientRepository patients,
                               PasswordEncoder passwordEncoder, JwtEncoder encoder, JwtDecoder decoder) {
        this.stays = stays;
        this.guestStays = guestStays;
        this.roomGuests = roomGuests;
        this.patients = patients;
        this.passwordEncoder = passwordEncoder;
        this.encoder = encoder;
        this.decoder = decoder;
    }

    /** The person enters their PIN. */
    @Transactional(noRollbackFor = ResponseStatusException.class) // a wrong try is counted
    public Verified verify(User room, Long stayId, String pin) {
        GuestStay stay = stayInRoom(room, stayId);
        Patient patient = patientOf(stay);
        checkNotLocked(stay);
        if (patient.getPortalPinHash() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "No PIN set yet – set your personal PIN first.");
        }
        if (pin == null || !passwordEncoder.matches(pin, patient.getPortalPinHash())) {
            failed(stay);
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Wrong PIN.");
        }
        stay.pinSucceeded();
        guestStays.save(stay);
        return issue(room, stay);
    }

    /** First time: date of birth + passport / ID number (or phone for the no-passport exception), then the new PIN. */
    @Transactional(noRollbackFor = ResponseStatusException.class)
    public Verified setUp(User room, Long stayId, String setupCode, LocalDate dateOfBirth, String document, String pin) {
        GuestStay stay = stayInRoom(room, stayId);
        checkNotLocked(stay);
        if (stay.getPinSetupCodeHash() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "No setup code for this person – ask the reception or the clinic for a new one.");
        }
        if (pin == null || !pin.matches("\\d{4,8}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The PIN must have 4 to 8 digits.");
        }
        boolean codeOk = passwordEncoder.matches(StayService.normalCode(setupCode), stay.getPinSetupCodeHash());
        if (!codeOk || !detailsMatch(stay, dateOfBirth, document)) {
            failed(stay);
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                    "The setup code or the details do not match. Ask the clinic or the reception for help.");
        }
        // setting a personal PIN is using the clinic portal: the person's record is made (or the known one linked) now
        Patient patient = stay.getPatientId() == null ? roomGuests.useClinic(room, stayId) : patientOf(stay);
        if (patient.getPortalPinHash() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "A PIN is already set. Forgot it? The clinic nurse can reset it after checking your ID.");
        }
        patient.setPortalPinHash(passwordEncoder.encode(pin));
        patients.save(patient);
        GuestStay used = stayInRoom(room, stayId);
        used.setPinSetupCodeHash(null); // one-time
        used.pinSucceeded();
        guestStays.save(used);
        return issue(room, used);
    }

    /** The patients the identity token in this request may read (empty without a valid token). */
    public List<Long> readablePatientIds(User room, String token) {
        if (token == null || token.isBlank()) return List.of();
        Jwt jwt;
        try {
            jwt = decoder.decode(token.trim());
        } catch (JwtException e) {
            return List.of();
        }
        if (!ISSUER.equals(jwt.getClaimAsString("iss")) || !room.getUsername().equals(jwt.getSubject())) return List.of();
        Object stayClaim = jwt.getClaims().get("stay");
        if (!(stayClaim instanceof Number n)) return List.of();
        List<GuestStay> inRoom = stays.inRoom(room);
        GuestStay verified = inRoom.stream().filter(s -> s.getId().equals(n.longValue())).findFirst().orElse(null);
        if (verified == null || verified.getPatientId() == null) return List.of();
        return readable(verified, inRoom);
    }

    /** Self, plus the children in the room this person is responsible for. */
    static List<Long> readable(GuestStay verified, List<GuestStay> inRoom) {
        List<Long> ids = new ArrayList<>(List.of(verified.getPatientId()));
        if (verified.isChild()) return ids;
        for (GuestStay s : inRoom) {
            if (s == verified || !s.isChild() || s.getPatientId() == null) continue;
            boolean guardian = verified.getId().equals(s.getGuardianStayId())
                    || (s.getGuardianStayId() == null && verified.isMainGuest());
            if (guardian) ids.add(s.getPatientId());
        }
        return ids;
    }

    /**
     * "Forgot my PIN" (the existing Forgot-password workflow, type PERSONAL_PIN_RESET): the guest proves who they are
     * with their date of birth and passport / ID number (or phone). Returns the verified stay; the request itself is
     * stored by PasswordController. Wrong details count as wrong tries.
     */
    @Transactional(noRollbackFor = ResponseStatusException.class)
    public GuestStay checkForgotPin(User room, Long stayId, LocalDate dateOfBirth, String document) {
        GuestStay stay = stayInRoom(room, stayId);
        checkNotLocked(stay);
        if (!detailsMatch(stay, dateOfBirth, document)) {
            failed(stay);
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                    "The details do not match the hotel's check-in. Please ask the reception.");
        }
        return stay; // no own phone: the reception gives the code in person after checking the passport / ID
    }

    /**
     * The reception approved a PIN request: the old PIN stops working and a new single-use activation code is made for
     * this guest only (the room password and the other guests are not touched). Returns the code for the e-mail.
     */
    @Transactional
    public String resetByReception(Long stayId) {
        GuestStay stay = guestStays.findById(stayId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Guest not found."));
        if (stay.getPatientId() != null) {
            patients.findById(stay.getPatientId()).ifPresent(p -> {
                p.setPortalPinHash(null);
                patients.save(p);
            });
        }
        stay.pinSucceeded(); // a lock ends too
        return stays.issueSetupCodes(List.of(stay)).get(0).code();
    }

    public boolean hasPin(Long patientId) {
        return patientId != null && patients.findById(patientId).map(p -> p.getPortalPinHash() != null).orElse(false);
    }

    private Verified issue(User room, GuestStay stay) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder().issuer(ISSUER).issuedAt(now).expiresAt(now.plus(MINUTES, ChronoUnit.MINUTES))
                .subject(room.getUsername()).claim("stay", stay.getId()).build();
        String token = encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
        return new Verified(token, MINUTES, stay.getPatientId(), readable(stay, stays.inRoom(room)));
    }

    private GuestStay stayInRoom(User room, Long stayId) {
        return stays.inRoom(room).stream().filter(s -> s.getId().equals(stayId)).findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "This person is not checked in to your room."));
    }

    private Patient patientOf(GuestStay stay) {
        if (stay.getPatientId() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Nothing to show yet – this person has not used the clinic.");
        }
        return patients.findById(stay.getPatientId()).orElseThrow();
    }

    private void checkNotLocked(GuestStay stay) {
        if (stay.getPinLockedUntil() != null && java.time.LocalDateTime.now().isBefore(stay.getPinLockedUntil())) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Too many wrong tries – try again in 15 minutes.");
        }
    }

    private void failed(GuestStay stay) {
        stay.pinFailed(java.time.LocalDateTime.now(), MAX_TRIES, 15);
        guestStays.save(stay);
    }

    /** Date of birth + passport / ID number as the hotel saved them (no-passport exception: the phone number). */
    private static boolean detailsMatch(GuestStay stay, LocalDate dateOfBirth, String document) {
        boolean dobOk = dateOfBirth != null && dateOfBirth.equals(stay.getDateOfBirth());
        String passport = Patient.normalPassport(stay.getPassportNumber());
        boolean documentOk = passport != null
                ? passport.equals(Patient.normalPassport(document))
                : stay.getPhone() != null && document != null && digits(stay.getPhone()).equals(digits(document))
                        && !digits(document).isEmpty();
        return dobOk && documentOk;
    }

    private static String digits(String s) {
        return s == null ? "" : s.replaceAll("\\D", "");
    }
}
