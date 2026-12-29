package com.resortclinic.backend.portal;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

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

import com.resortclinic.backend.mail.EmailSender;
import com.resortclinic.backend.patient.Patient;
import com.resortclinic.backend.patient.PatientRepository;
import com.resortclinic.backend.portal.PortalGuestService.PortalAccess;
import com.resortclinic.backend.portal.PortalGuestService.PortalPerson;
import com.resortclinic.backend.user.User;

/**
 * Who is reading? (gap G2; made independent of the hotel in Dec 2026.)
 *
 * The hotel opens a login and can reset its password, so a login alone must never show medical information. Before the
 * portal shows anything, the person enters their OWN PIN. The PIN belongs to the clinic: it is stored on the clinic's
 * patient record, compared with the clinic's data, and only the clinic can replace it. The answer is a 30-minute identity
 * token (header X-Identity-Token) for the person's own records and those of the children they are the guardian of.
 *
 *   first time    the person registers in the portal: a verification code goes to their e-mail, then they choose the PIN
 *                 (without e-mail they choose the PIN at once – the record is new and empty), or
 *                 the clinic registered them and gives a one-time code after seeing the passport / ID
 *   PIN forgotten date of birth (the clinic's record) -> one-time code to the e-mail the patient gave the CLINIC;
 *                 without e-mail: the request goes to the NURSE, who gives a code in person
 *
 * Somebody ALONE behind the login enters the PIN once per sign-in instead of every 30 minutes: nobody shares the login. It is
 * still asked once, because the hotel can reset the room password. As soon as a second person checks in to the room, that long
 * token stops working and the 30 minutes apply again.
 *
 * Five wrong tries lock the person for 15 minutes. Emergency reports never need a PIN.
 */
@Service
public class PortalIdentityService {

    public static final String IDENTITY_HEADER = "X-Identity-Token";
    public static final String ISSUER = "resort-clinic-identity";
    private static final long MINUTES = 30;
    private static final long MINUTES_ALONE = 30 * 24 * 60; // ends earlier with the login itself
    private static final int MAX_TRIES = 5;
    private static final int CODE_HOURS = 24;
    private static final String CODE_LETTERS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"; // no 0/O, 1/I
    private static final SecureRandom RANDOM = new SecureRandom();

    static final String FORGOT_ANSWER = "If the date of birth is right, a one-time code is on its way to the e-mail address you gave the "
            + "clinic. No e-mail? The nurse at the clinic has your request and gives you a code when you show your passport / ID.";

    public record Verified(String token, long expiresInMinutes, boolean alone, Long patientId, List<Long> readablePatientIds) {
    }

    private final PortalGuestService guests;
    private final PatientRepository patients;
    private final PasswordEncoder passwordEncoder;
    private final JwtEncoder encoder;
    private final JwtDecoder decoder;
    private final EmailSender mail;

    public PortalIdentityService(PortalGuestService guests, PatientRepository patients, PasswordEncoder passwordEncoder,
                                 JwtEncoder encoder, JwtDecoder decoder, EmailSender mail) {
        this.guests = guests;
        this.patients = patients;
        this.passwordEncoder = passwordEncoder;
        this.encoder = encoder;
        this.decoder = decoder;
        this.mail = mail;
    }

    /** The person enters their PIN. */
    @Transactional(noRollbackFor = ResponseStatusException.class) // a wrong try is counted
    public Verified verify(User account, String ref, String pin) {
        Patient patient = patientOf(account, ref);
        checkNotLocked(patient);
        if (patient.getPortalPinHash() == null) {
            throw status(HttpStatus.CONFLICT, "No PIN set yet – ask the nurse at the clinic for a one-time code.");
        }
        if (pin == null || !passwordEncoder.matches(pin, patient.getPortalPinHash())) throw wrong(patient, "Wrong PIN.");
        patient.pinSucceeded();
        return issue(account, ref, patients.save(patient));
    }

    /** A new PIN with the clinic's one-time code and the date of birth on the clinic's record. */
    @Transactional(noRollbackFor = ResponseStatusException.class)
    public Verified setUp(User account, String ref, String code, LocalDate dateOfBirth, String pin) {
        Patient patient = patientOf(account, ref);
        checkNotLocked(patient);
        if (pin == null || !pin.matches("\\d{4,8}")) throw status(HttpStatus.BAD_REQUEST, "The PIN must have 4 to 8 digits.");
        boolean ok = patient.getPinCodeHash() != null && LocalDateTime.now().isBefore(patient.getPinCodeExpiresAt())
                && passwordEncoder.matches(normalCode(code), patient.getPinCodeHash()) && patient.getDateOfBirth().equals(dateOfBirth);
        if (!ok) throw wrong(patient, "The code or the date of birth is not right, or the code has expired. The nurse at the clinic can give you a new one.");
        patient.setPortalPinHash(passwordEncoder.encode(pin));
        patient.setPinCode(null, null); // one-time
        patient.pinSucceeded();
        return issue(account, ref, patients.save(patient));
    }

    /** "Forgot my PIN": the answer is always the same, so nobody learns whether the details were right. */
    @Transactional
    public String forgot(User account, String ref, LocalDate dateOfBirth) {
        Patient patient = patientOf(account, ref);
        boolean waiting = patient.getPinCodeExpiresAt() != null
                && patient.getPinCodeExpiresAt().isAfter(LocalDateTime.now().plusHours(CODE_HOURS).minusMinutes(2)); // one mail in two minutes
        if (!patient.getDateOfBirth().equals(dateOfBirth)) return FORGOT_ANSWER;
        if (patient.getEmail() == null || !mail.isConfigured()) {
            if (patient.getPinHelpRequestedAt() == null) {
                patient.setPinHelpRequestedAt(LocalDateTime.now());
                patients.save(patient);
            }
        } else if (!waiting) {
            sendCode(patient);
        }
        return FORGOT_ANSWER;
    }

    /** The verification code to the patient's own e-mail. Not sent: 503, and the code is taken back. */
    void sendCode(Patient patient) {
        if (!mail.isConfigured() || !mail.sendPinCode(patient.getEmail(), patient.getLanguage(), patient.getFullName(), newCode(patient))) {
            throw status(HttpStatus.SERVICE_UNAVAILABLE, "The e-mail could not be sent right now. Please try again later, or ask the nurse at the clinic.");
        }
    }

    /** The nurse, after checking the passport / ID: the old PIN stops working, a one-time code is shown once. */
    @Transactional
    public String codeFromClinic(Long patientId) {
        Patient patient = patients.findById(patientId).orElseThrow(() -> status(HttpStatus.NOT_FOUND, "Patient not found."));
        patient.setPortalPinHash(null);
        patient.pinSucceeded(); // a lock ends too
        return newCode(patient);
    }

    /** Who waits for the nurse: forgot the PIN and has no e-mail. A person who left the hotel is no longer listed. */
    @Transactional(readOnly = true)
    public List<PinRequest> waitingForNurse() {
        return patients.findByPinHelpRequestedAtIsNotNullAndMergedIntoIdIsNullAndHiddenAtIsNullOrderByPinHelpRequestedAtAsc().stream()
                .map(p -> new PinRequest(p.getId(), p.getFullName(), guests.access(p.getId()), p.getPinHelpRequestedAt()))
                .filter(r -> r.access().active()).toList();
    }

    public record PinRequest(Long patientId, String name, PortalAccess access, LocalDateTime requestedAt) {
    }

    private String newCode(Patient patient) {
        patient.setPinHelpRequestedAt(null); // answered
        StringBuilder code = new StringBuilder();
        for (int k = 0; k < 8; k++) code.append(CODE_LETTERS.charAt(RANDOM.nextInt(CODE_LETTERS.length())));
        patient.setPinCode(passwordEncoder.encode(code.toString()), LocalDateTime.now().plusHours(CODE_HOURS));
        patients.save(patient);
        return code.toString();
    }

    /** The patients the identity token of this request may read (empty without a valid token). */
    @Transactional(readOnly = true)
    public List<Long> readablePatientIds(User account, String token) {
        if (token == null || token.isBlank()) return List.of();
        Jwt jwt;
        try {
            jwt = decoder.decode(token.trim());
        } catch (JwtException e) {
            return List.of();
        }
        if (!ISSUER.equals(jwt.getClaimAsString("iss")) || !account.getUsername().equals(jwt.getSubject())) return List.of();
        List<PortalPerson> people = guests.people(account);
        if (Boolean.TRUE.equals(jwt.getClaimAsBoolean("alone")) && people.size() > 1) return List.of(); // shared now
        return people.stream().filter(p -> p.ref().equals(jwt.getClaimAsString("guest")) && p.patientId() != null
                        // a new PIN ends the older identity tokens
                        && pinMark(p.patientId()).equals(jwt.getClaimAsString("pin")))
                .findFirst().map(p -> readable(p, people)).orElse(List.of());
    }

    /** The person, plus the children whose guardian they are on the clinic's record. */
    static List<Long> readable(PortalPerson verified, List<PortalPerson> people) {
        List<Long> ids = new ArrayList<>(List.of(verified.patientId()));
        if (verified.child()) return ids;
        people.stream().filter(p -> p.child() && verified.patientId().equals(p.guardianPatientId()))
                .forEach(p -> ids.add(p.patientId()));
        return ids;
    }

    Verified issue(User account, String ref, Patient patient) {
        patients.flush();
        Instant now = Instant.now();
        List<PortalPerson> people = guests.people(account);
        boolean alone = people.size() == 1;
        long minutes = alone ? MINUTES_ALONE : MINUTES;
        JwtClaimsSet claims = JwtClaimsSet.builder().issuer(ISSUER).issuedAt(now).expiresAt(now.plus(minutes, ChronoUnit.MINUTES))
                .subject(account.getUsername()).claim("guest", ref).claim("pin", pinMark(patient.getId())).claim("alone", alone).build();
        String token = encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
        return new Verified(token, minutes, alone, patient.getId(), readable(guests.person(account, ref), people));
    }

    /** A few characters of the BCrypt hash's end: changes with every new PIN, says nothing about it. */
    private String pinMark(Long patientId) {
        String hash = patients.findById(patientId).map(Patient::getPortalPinHash).orElse(null);
        return hash == null ? "" : Integer.toHexString(hash.hashCode());
    }

    private Patient patientOf(User account, String ref) {
        PortalPerson person = guests.person(account, ref);
        if (person.patientId() == null) {
            throw status(HttpStatus.CONFLICT, "Nothing to show yet – this person has not registered at the clinic.");
        }
        return patients.findById(person.patientId()).orElseThrow();
    }

    private static void checkNotLocked(Patient patient) {
        if (patient.getPinLockedUntil() != null && LocalDateTime.now().isBefore(patient.getPinLockedUntil())) {
            throw status(HttpStatus.TOO_MANY_REQUESTS, "Too many wrong tries – try again in 15 minutes.");
        }
    }

    private ResponseStatusException wrong(Patient patient, String message) {
        patient.pinFailed(LocalDateTime.now(), MAX_TRIES, 15);
        patients.save(patient);
        return status(HttpStatus.UNAUTHORIZED, message);
    }

    static String normalCode(String code) {
        return code == null ? "" : code.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
    }

    private static ResponseStatusException status(HttpStatus status, String message) {
        return new ResponseStatusException(status, message);
    }
}
