package com.resortclinic.backend.hotel;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.resortclinic.backend.auth.PasswordResetRequestRepository;
import com.resortclinic.backend.auth.RoomAccountController.RoomDto;
import com.resortclinic.backend.hotel.HotelDtos.CheckInRequest;
import com.resortclinic.backend.hotel.HotelDtos.CheckInResult;
import com.resortclinic.backend.hotel.HotelDtos.EmployeeRequest;
import com.resortclinic.backend.hotel.HotelDtos.EmployeeResult;
import com.resortclinic.backend.hotel.HotelDtos.Person;
import com.resortclinic.backend.patient.Patient;
import com.resortclinic.backend.patient.PatientRepository;
import com.resortclinic.backend.patient.PatientRequest;
import com.resortclinic.backend.stay.GuestStay;
import com.resortclinic.backend.stay.GuestStay.PersonDetails;
import com.resortclinic.backend.stay.RoomGuestService;
import com.resortclinic.backend.stay.StayService;
import com.resortclinic.backend.user.Role;
import com.resortclinic.backend.user.User;
import com.resortclinic.backend.user.UserRepository;

/**
 * The hotel opens and closes the guests' room logins (owner: Menna). Doctors and nurses cannot.
 *
 * Check-in registers EVERYBODY in the room (main guest + companions; children get the main guest as guardian), one
 * guest_stays row each. No patient record is made: the clinic sees a hotel guest only when they use the clinic
 * (RoomGuestService.useClinic). A guest the clinic already knows (same name and date of birth – e.g. a walk-in treated
 * before, or last year's guest) is linked at once, so the follow-ups planned for them show in the room login.
 */
@Service
public class HotelService {

    private static final SecureRandom RANDOM = new SecureRandom();
    public static final String STAFF_HOUSING = "Staff housing";

    private final UserRepository users;
    @org.springframework.beans.factory.annotation.Autowired private com.resortclinic.backend.auth.DemoAccounts demo; // the login-page demo logins stay as they are
    private final PatientRepository patients;
    private final PasswordEncoder passwordEncoder;

    private final PasswordResetRequestRepository resetRequests;
    private final StayService stays;
    private final RoomGuestService roomGuests;
    private final com.resortclinic.backend.mail.EmailSender mail;
    private com.resortclinic.backend.stay.RoomIdentityService roomIdentity;

    @org.springframework.beans.factory.annotation.Autowired
    void setRoomIdentity(@org.springframework.context.annotation.Lazy com.resortclinic.backend.stay.RoomIdentityService roomIdentity) {
        this.roomIdentity = roomIdentity;
    }
    private final com.resortclinic.backend.patient.PatientIdentityService identity;

    public HotelService(UserRepository users, PatientRepository patients, PasswordEncoder passwordEncoder,
                        PasswordResetRequestRepository resetRequests, StayService stays, RoomGuestService roomGuests,
                        com.resortclinic.backend.mail.EmailSender mail,
                        com.resortclinic.backend.patient.PatientIdentityService identity) {
        this.mail = mail;
        this.identity = identity;
        this.resetRequests = resetRequests;
        this.stays = stays;
        this.roomGuests = roomGuests;
        this.users = users;
        this.patients = patients;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional(readOnly = true)
    public List<RoomDto> rooms(String scope) {
        return users.findByRoleAndPhoneNumberIsNullOrderByUsername(Role.PATIENT).stream()
                .filter(u -> scope == null || u.getUsername().toUpperCase().startsWith(scope + "-"))
                .map(u -> RoomDto.of(u, stays.inRoom(u), true))
                .toList();
    }

    @Transactional
    public CheckInResult checkIn(CheckInRequest r, String scope) {
        String roomId = r.roomId().trim().toUpperCase();
        requireOwnHotel(roomId, scope);
        String hotel = Hotels.nameOf(roomId).orElseThrow(() -> bad("Unknown hotel code in " + roomId
                + " – use " + String.join(", ", Hotels.NAMES.keySet().stream().sorted().toList()) + "."));
        LocalDate today = LocalDate.now();
        if (r.arrivalDate().isAfter(today)) throw bad("The guest is checked in on the arrival day, not before.");
        if (r.departureDate().isBefore(today)) throw bad("The departure date is in the past.");
        if (r.departureDate().isBefore(r.arrivalDate())) throw bad("The departure date cannot be before the arrival date.");
        if (r.guest().phone() == null || r.guest().phone().isBlank()) {
            throw bad("The guest's phone number is needed: the clinic calls it back, and the guest uses it to get a new room password.");
        }
        if (GuestStay.isChild(r.guest().dateOfBirth(), r.arrivalDate())) {
            throw bad("The main guest must be an adult (18 or older). Children are checked in with their parent.");
        }

        List<Person> people = new ArrayList<>();
        people.add(r.guest());
        if (r.companions() != null) people.addAll(r.companions());
        Set<String> seen = new HashSet<>();
        for (Person p : people) {
            if (!seen.add(RoomGuestService.normalName(p.fullName()) + "|" + p.dateOfBirth())) {
                throw bad(p.fullName().trim() + " is entered twice.");
            }
            if (p.passportOrNull() != null && !seen.add("passport|" + Patient.normalPassport(p.passportNumber()))) {
                throw bad("The passport / ID number " + Patient.normalPassport(p.passportNumber()) + " is entered twice.");
            }
        }

        // The hotel knows its rooms: a room the clinic has not seen yet gets its account now
        User room = users.findByUsername(roomId.toLowerCase()).filter(User::isRoomAccount)
                .orElseGet(() -> users.save(User.emptyRoom(roomId)));
        if (room.canLogIn(today) && !stays.inRoom(room).isEmpty()) {
            throw conflict("Room " + roomId + " is still occupied by " + room.getFullName() + " – check the guests out first.");
        }
        for (Person p : people) {
            roomGuests.inAnyRoom(p.fullName(), p.dateOfBirth(), p.passportNumber()).ifPresent(other -> {
                throw conflict(other.getFullName() + " is already checked in to room " + other.getRoom() + ".");
            });
        }

        // Guests the clinic already knows are linked at once (their history and planned follow-ups go with them)
        Map<Integer, Long> known = new HashMap<>();
        List<String> knownNames = new ArrayList<>();
        for (int i = 0; i < people.size(); i++) {
            Person g = people.get(i);
            Optional<Patient> found = roomGuests.findKnown(g.fullName(), g.dateOfBirth(), g.passportNumber());
            if (found.isEmpty()) continue;
            Patient patient = found.get();
            String phone = g.phone() != null && !g.phone().isBlank() ? g.phone() : r.guest().phone();
            patient.updateFromHotel(Patient.Type.GUEST, hotel, Hotels.roomNumber(roomId), r.arrivalDate(), r.departureDate(),
                    phone, g.address(), g.nationality(), g.language(), g.passportOrNull(), g.reasonOrNull());
            patients.save(patient);
            known.put(i, patient.getId());
            knownNames.add(patient.getFullName());
        }

        boolean generated = r.password() == null || r.password().isBlank();
        String password = generated ? newPassword() : r.password();
        resetRequests.closePendingFor(room.getId()); // a request of the guests before must not reach these guests' room
        String mainName = r.guest().fullName().trim();
        room.checkIn(null, mainName, passwordEncoder.encode(password), r.departureDate());
        room = users.save(room);
        List<GuestStay> opened = stays.open(room, hotel, r.arrivalDate(), r.departureDate(),
                people.stream().map(HotelService::details).toList(), known); // kept for ever (guest_stays)
        for (int i = 0; i < opened.size(); i++) opened.get(i).setEmail(people.get(i).email()); // optional, per adult
        if (r.email() != null && !r.email().isBlank()) opened.get(0).setEmail(r.email()); // the main guest comes first
        // a temporary password goes to the main guest's e-mail when e-mail is set up (otherwise the desk shows it)
        boolean emailSent = generated && mail.sendPassword(r.email(), r.guest().language(), roomId, password);
        return new CheckInResult(roomId, hotel, mainName, opened.stream().map(GuestStay::getFullName).toList(), knownNames,
                r.departureDate(), generated ? password : null, emailSent,
                stays.issueSetupCodes(opened)); // G2: each guest's one-time code for their personal PIN, given at the desk
    }

    private static PersonDetails details(Person p) {
        return new PersonDetails(p.fullName(), p.dateOfBirth(), p.sex(), p.nationality(), p.phone(), p.address(), p.language(),
                p.passportOrNull(), p.reasonOrNull());
    }

    /** The guests leave: the room login stops at once and the room is free for the next guests. */
    @Transactional
    public RoomDto checkOut(String roomId, String scope) {
        User room = room(roomId, scope);
        LocalDate today = LocalDate.now();
        // the stays move to the checked-out guests (guest_stays), nothing is deleted
        stays.close(room, false).stream().map(GuestStay::getPatientId).filter(Objects::nonNull)
                .forEach(id -> patients.findById(id).ifPresent(p -> {
                    if (p.getDepartureDate() == null || p.getDepartureDate().isAfter(today)) p.changeDeparture(today); // left early
                }));
        room.checkOut();
        resetRequests.closePendingFor(room.getId());
        return RoomDto.of(users.save(room), List.of(), true);
    }

    /** The stay is extended or shortened: the room login works until the end of the new day. */
    @Transactional
    public RoomDto changeDeparture(String roomId, LocalDate departure, String scope) {
        User room = room(roomId, scope);
        LocalDate today = LocalDate.now();
        if (!room.canLogIn(today) || stays.inRoom(room).isEmpty()) throw conflict("Room " + roomId.toUpperCase() + " is empty.");
        if (departure.isBefore(today)) throw bad("The departure date is in the past.");
        room.changeCheckOutDate(departure);
        List<GuestStay> changed = stays.changeDeparture(room, departure);
        changed.stream().map(GuestStay::getPatientId).filter(Objects::nonNull)
                .forEach(id -> patients.findById(id).ifPresent(p -> p.changeDeparture(departure)));
        return RoomDto.of(users.save(room), changed, true);
    }

    /** A resort employee: patient record (type STAFF) + portal account with the phone number as username. */
    @Transactional
    public EmployeeResult registerEmployee(EmployeeRequest r) {
        Person e = r.person();
        if (e.phone() == null || e.phone().isBlank()) throw bad("The employee needs a phone number (it is the username).");
        String username = e.phone().replace(" ", "");
        Optional<Patient> known = findKnown(e, Patient.Type.STAFF);
        if (known.flatMap(p -> users.findByPatientId(p.getId())).isPresent()) {
            throw conflict(e.fullName().trim() + " already has a portal account.");
        }
        if (users.existsByUsername(username)) throw conflict("An account with the phone number " + e.phone() + " already exists.");

        // G1: the record is never linked on name + date of birth alone – a new one is made and, if it may duplicate
        // another record, listed for the clinic to decide (the hotel never sees clinic records)
        Patient employee = newPatient(e, Patient.Type.STAFF);
        String housing = r.housing() == null || r.housing().isBlank() ? STAFF_HOUSING : r.housing().trim();
        employee.updateFromHotel(Patient.Type.STAFF, housing, r.room(), null, null,
                e.phone(), e.address(), e.nationality(), e.language(), e.passportOrNull(), e.reasonOrNull());
        employee = patients.save(employee);
        identity.openReviews(employee.getId(), identity.candidates(employee.getFullName(), employee.getDateOfBirth(),
                employee.getPhone(), employee.getPassportNumber(), employee.getId()), "EMPLOYEE_REGISTRATION");

        String password = newPassword();
        users.save(User.patientAccount(employee.getFullName(), username, passwordEncoder.encode(password), employee.getId()));
        return new EmployeeResult(employee.getId(), employee.getFullName(), true, username, password);
    }

    /** The resort employees with a portal account (phone login), active or deactivated (G4). */
    @Transactional(readOnly = true)
    public List<EmployeeAccount> employees() {
        return users.findByRole(com.resortclinic.backend.user.Role.PATIENT).stream()
                .filter(u -> !u.isRoomAccount() && u.getPatientId() != null)
                .map(u -> new EmployeeAccount(u.getPatientId(), u.getFullName(), u.getUsername(), u.isActive(),
                        u.getDeactivatedAt(), u.getDeactivationReason()))
                .sorted(java.util.Comparator.comparing(EmployeeAccount::name)).toList();
    }

    public record EmployeeAccount(Long patientId, String name, String username, boolean active,
                                  java.time.LocalDateTime deactivatedAt, String deactivationReason) {
    }

    /** An employee leaves: the portal login stops; the patient record, visits and history stay (G4). */
    @Transactional
    public EmployeeAccount setEmployeeActive(Long patientId, boolean active, String reason, Long hotelUserId) {
        User account = users.findByPatientId(patientId).filter(u -> !u.isRoomAccount())
                .orElseThrow(() -> new org.springframework.web.server.ResponseStatusException(
                        org.springframework.http.HttpStatus.NOT_FOUND, "No employee account for this person."));
        if (active) account.reactivate();
        else account.deactivate(hotelUserId, reason);
        account = users.save(account);
        return new EmployeeAccount(account.getPatientId(), account.getFullName(), account.getUsername(), account.isActive(),
                account.getDeactivatedAt(), account.getDeactivationReason());
    }

    /** Same date of birth and the same name (spaces and capital letters ignored). */
    private Optional<Patient> findKnown(Person person, Patient.Type type) {
        String name = normalName(person.fullName());
        return patients.findByDateOfBirth(person.dateOfBirth()).stream()
                .filter(p -> p.getPatientType() == type && normalName(p.getFullName()).equals(name))
                .findFirst();
    }

    private static String normalName(String name) {
        return name.trim().replaceAll("\\s+", " ").toLowerCase();
    }

    private Patient newPatient(Person p, Patient.Type type) {
        return new Patient(new PatientRequest(p.fullName().trim(), p.dateOfBirth(), p.sex(), p.nationality().trim(), p.phone(),
                p.address(), type.name(), null, null, null, null, null, p.language(), null, null, p.passportOrNull(),
                p.reasonOrNull()));
    }

    /**
     * New guest in the room, or the guest forgot the password at the desk: a new temporary password (shown once),
     * the guest must choose an own one at the next sign-in. Waiting "forgot password" requests are closed.
     */
    @Transactional
    public NewPassword newRoomPassword(String roomId, String scope) {
        User room = room(roomId, scope);
        demo.requireChangeable(room);
        if (!room.canLogIn(LocalDate.now()) || stays.inRoom(room).isEmpty()) throw conflict("Room " + roomId.toUpperCase() + " is empty.");
        String password = newPassword();
        room.changePassword(passwordEncoder.encode(password), true);
        resetRequests.closePendingFor(room.getId());
        users.save(room);
        String login = room.getUsername().toUpperCase();
        GuestStay main = stays.inRoom(room).stream().filter(s -> s.getEmail() != null)
                .sorted(java.util.Comparator.comparing(s -> !s.isMainGuest())).findFirst().orElse(null);
        String email = main == null ? null : main.getEmail();
        String language = main == null ? null : main.getLanguage();
        return new NewPassword(login, room.getFullName(), password, email, language,
                mail.sendPassword(email, language, login, password));
    }

    public record NewPinCode(String roomId, String guestName, String code) {
    }

    /** In person at the desk (see HotelController): a guest of a room of this hotel, staying now. */
    @Transactional
    public NewPinCode newPinCode(Long stayId, String scope) {
        User room = users.findAll().stream().filter(User::isRoomAccount)
                .filter(u -> stays.inRoom(u).stream().anyMatch(s -> s.getId().equals(stayId)))
                .findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "This guest is not staying here now."));
        requireOwnHotel(room.getUsername(), scope);
        GuestStay guest = stays.inRoom(room).stream().filter(s -> s.getId().equals(stayId)).findFirst().orElseThrow();
        return new NewPinCode(room.getUsername().toUpperCase(), guest.getFullName(), roomIdentity.resetByReception(stayId));
    }

    /** email: of the guest it was sent to (null = no e-mail on record); emailSent: false = the desk gives it in person. */
    public record NewPassword(String roomId, String guestName, String temporaryPassword, String email, String language,
                              boolean emailSent) {
    }

    /** A reception works only on the rooms of its own hotel. */
    static void requireOwnHotel(String roomId, String scope) {
        if (scope != null && !roomId.trim().toUpperCase().startsWith(scope + "-")) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Room " + roomId.toUpperCase() + " belongs to another hotel.");
        }
    }

    private User room(String roomId, String scope) {
        requireOwnHotel(roomId, scope);
        return users.findByUsername(roomId.trim().toLowerCase())
                .filter(User::isRoomAccount)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown room " + roomId + "."));
    }

    private static String newPassword() {
        return String.format("%06d", RANDOM.nextInt(1_000_000));
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
