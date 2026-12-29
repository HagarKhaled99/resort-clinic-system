package com.resortclinic.backend.portal;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.resortclinic.backend.exchange.HotelGuestDirectory;
import com.resortclinic.backend.exchange.HotelGuestDirectory.HotelGuest;
import com.resortclinic.backend.exchange.ResortPlaces;
import com.resortclinic.backend.patient.Patient;
import com.resortclinic.backend.patient.PatientIdentityService;
import com.resortclinic.backend.patient.PatientRepository;
import com.resortclinic.backend.patient.PatientRequest;
import com.resortclinic.backend.user.User;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Who stands behind a portal login, and when they become clinic patients (owner: Hagar; redesigned Dec 2026).
 *
 * The hotel only tells the clinic the NAME and the ROOM of the people in it. A guest becomes a patient when they register
 * for care – themselves in the portal, or with the nurse. Everything the clinic needs (date of birth, phone, passport …)
 * is asked from the patient then. A record that looks like the same person is never linked by itself: the staff compare the
 * two in "Possible duplicates" (PatientIdentityService) and decide with the patient in front of them.
 */
@Service
public class PortalGuestService {

    /** One person behind the login. child / guardian / pinSet come from the clinic's own record (registered people only). */
    public record PortalPerson(String ref, String name, String room, String hotel, Long patientId, boolean registered,
                               boolean child, Long guardianPatientId, boolean pinSet) {
    }

    /** What the patient tells the clinic. The name is not sent: it is the one the login belongs to. */
    public record Registration(
            @NotNull @PastOrPresent(message = "Date of birth cannot be in the future") LocalDate dateOfBirth,
            @NotBlank @Pattern(regexp = "(?i)FEMALE|MALE", message = "Sex must be FEMALE or MALE") String sex,
            @NotBlank @Size(max = 60) String nationality,
            @Pattern(regexp = "^\\+\\d{1,4} \\d{6,12}$", message = "Phone must look like +20 1001234567") String phone,
            @Email(message = "Please check the e-mail address") @Size(max = 120) String email,
            @Pattern(regexp = "en|ar|de|it|ru|pl", message = "Language must be en, ar, de, it, ru or pl") String language,
            @Pattern(regexp = "^[A-Za-z0-9 -]{5,20}$", message = "Passport / ID number: 5 to 20 letters or digits") String passportNumber,
            @Size(max = 200) String noPassportReason,
            @Size(max = 200) String address,
            LocalDate arrivalDate,
            LocalDate departureDate,
            @Size(max = 100) String travelCompany,
            @Pattern(regexp = "^\\+\\d{1,4} \\d{6,12}$", message = "The tour guide's phone must look like +20 1001234567") String tourGuidePhone,
            @Pattern(regexp = "\\d{4,8}", message = "The PIN must have 4 to 8 digits.") String pin) {
    }

    private final HotelGuestDirectory directory;
    private final PatientStayRepository links;
    private final PatientRepository patients;
    private final PatientIdentityService identity;
    private final PasswordEncoder passwordEncoder;

    public PortalGuestService(HotelGuestDirectory directory, PatientStayRepository links, PatientRepository patients,
                              PatientIdentityService identity, PasswordEncoder passwordEncoder) {
        this.directory = directory;
        this.links = links;
        this.patients = patients;
        this.identity = identity;
        this.passwordEncoder = passwordEncoder;
    }

    /** Everybody behind this login: the people in the room, or the one resort employee. */
    @Transactional(readOnly = true)
    public List<PortalPerson> people(User account) {
        return people(directory.ofAccount(account.getId()));
    }

    /** A walk-in: the people in this room. */
    @Transactional(readOnly = true)
    public List<PortalPerson> peopleInRoom(String roomId) {
        List<PortalPerson> found = people(directory.inRoom(roomId));
        if (found.isEmpty()) throw status(HttpStatus.NOT_FOUND, "Nobody is checked in to room " + roomId.trim().toUpperCase() + ".");
        return found;
    }

    private List<PortalPerson> people(List<HotelGuest> guests) {
        if (guests.isEmpty()) return List.of();
        Map<String, Long> patientOf = links.findByGuestRefIn(guests.stream().map(HotelGuest::reference).toList()).stream()
                .collect(Collectors.toMap(PatientStay::getGuestRef, PatientStay::getPatientId));
        return guests.stream().map(g -> {
            Patient p = patientOf.containsKey(g.reference()) ? patients.findById(patientOf.get(g.reference())).orElse(null) : null;
            return new PortalPerson(g.reference(), g.name(), g.room(), ResortPlaces.hotelOf(g.room()), p == null ? null : p.getId(),
                    p != null, p != null && p.isChildOn(LocalDate.now()), p == null ? null : p.getGuardianPatientId(),
                    p != null && p.getPortalPinHash() != null);
        }).toList();
    }

    /** Patient records of the people behind the login who have registered at the clinic. */
    @Transactional(readOnly = true)
    public List<Long> patientIds(User account) {
        return people(account).stream().map(PortalPerson::patientId).filter(Objects::nonNull).toList();
    }

    public PortalPerson person(User account, String ref) {
        return people(account).stream().filter(p -> p.ref().equals(ref)).findFirst()
                .orElseThrow(() -> status(HttpStatus.NOT_FOUND, "This person does not belong to your login."));
    }

    /**
     * The person registers for care in the portal. Always a NEW record – what somebody types in a shared room login never
     * opens an existing medical record. An adult gets a verification code by e-mail (or chooses
     * the PIN at once); a child is registered by a parent or guardian
     * who has shown who they are (verified = the patients the caller's identity token may read).
     */
    @Transactional
    public Patient register(User account, String ref, Registration r, List<Long> verified) {
        PortalPerson person = person(account, ref);
        if (person.registered()) throw status(HttpStatus.CONFLICT, person.name() + " is already registered at the clinic.");
        boolean child = r.dateOfBirth().plusYears(18).isAfter(LocalDate.now());
        Long guardian = null;
        if (child) {
            guardian = people(account).stream().filter(p -> p.patientId() != null && !p.child() && verified.contains(p.patientId()))
                    .map(PortalPerson::patientId).findFirst().orElseThrow(() -> status(HttpStatus.FORBIDDEN,
                            "A child is registered by a parent or guardian: register yourself and enter your PIN first."));
        } else if (r.pin() == null && (r.email() == null || r.email().isBlank())) {
            throw status(HttpStatus.BAD_REQUEST, "Choose a personal PIN of 4 to 8 digits, or give an e-mail address for the verification code.");
        }
        if (!PatientRequest.passportOrException(r.passportNumber(), r.noPassportReason(), r.phone())) {
            throw status(HttpStatus.BAD_REQUEST, PatientRequest.PASSPORT_RULE);
        }
        if (r.arrivalDate() != null && r.departureDate() != null && r.departureDate().isBefore(r.arrivalDate())) {
            throw status(HttpStatus.BAD_REQUEST, "The departure date cannot be before the arrival date.");
        }
        boolean employee = !account.isRoomAccount();
        Patient patient = new Patient(new PatientRequest(person.name(), r.dateOfBirth(), r.sex(), r.nationality(), r.phone(), r.address(),
                employee ? "STAFF" : "GUEST", employee ? ResortPlaces.STAFF_HOUSING : person.hotel(), ResortPlaces.numberOf(person.room()),
                null, null, null, r.language(), r.arrivalDate(), r.departureDate(), r.passportNumber(), r.noPassportReason(), null,
                r.email(), guardian, r.travelCompany(), r.tourGuidePhone()));
        if (!child && r.pin() != null) patient.setPortalPinHash(passwordEncoder.encode(r.pin()));
        patient = patients.saveAndFlush(patient);
        links.saveAndFlush(new PatientStay(ref, patient.getId(), person.room(), employee ? ResortPlaces.STAFF_HOUSING : person.hotel(), r.departureDate()));
        identity.openReviews(patient.getId(), identity.candidates(patient.getFullName(), patient.getDateOfBirth(),
                patient.getPhone(), patient.getPassportNumber(), patient.getId()), "ROOM_PORTAL");
        return patient;
    }

    /** At the clinic: the staff have the person in front of them and connect their record with the room login. */
    @Transactional
    public void link(Long patientId, String ref) {
        Patient patient = patients.findById(patientId).orElseThrow(() -> status(HttpStatus.NOT_FOUND, "Patient not found."));
        if (!directory.isPresent(ref)) throw status(HttpStatus.NOT_FOUND, "This guest is not staying in the hotel any more.");
        links.findByGuestRef(ref).ifPresent(l -> {
            if (!l.getPatientId().equals(patientId)) throw status(HttpStatus.CONFLICT, "This guest is already registered as another patient.");
        });
        if (links.findByGuestRef(ref).isEmpty()) {
            links.saveAndFlush(new PatientStay(ref, patientId, patient.fullRoom(), patient.getPlaceOfStay(), patient.getDepartureDate()));
        }
    }

    /** Can this patient open the portal now, and in which room login? */
    @Transactional(readOnly = true)
    public PortalAccess access(Long patientId) {
        Patient patient = patients.findById(patientId).orElseThrow(() -> status(HttpStatus.NOT_FOUND, "Patient not found."));
        PatientStay open = links.findByPatientIdAndEndedAtIsNull(patientId).stream()
                .filter(l -> directory.isPresent(l.getGuestRef())).findFirst().orElse(null);
        return new PortalAccess(open != null, open == null ? null : open.getRoom(), patient.getPortalPinHash() != null,
                patient.getGuardianPatientId());
    }

    public record PortalAccess(boolean active, String room, boolean pinSet, Long guardianPatientId) {
    }

    /** Every night: a person who left the hotel has no portal login any more, so the clinic closes its note. */
    @Scheduled(cron = "0 15 0 * * *")
    @Transactional
    public void endFinishedStays() {
        links.findByEndedAtIsNull().stream().filter(l -> !directory.isPresent(l.getGuestRef()))
                .forEach(l -> l.end(LocalDateTime.now()));
    }

    static ResponseStatusException status(HttpStatus status, String message) {
        return new ResponseStatusException(status, message);
    }
}
