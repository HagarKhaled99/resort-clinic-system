package com.resortclinic.backend.auth;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.resortclinic.backend.patient.PatientRepository;
import com.resortclinic.backend.stay.GuestStay;
import com.resortclinic.backend.stay.StayService;
import com.resortclinic.backend.user.CurrentUserService;
import com.resortclinic.backend.user.Role;
import com.resortclinic.backend.user.User;
import com.resortclinic.backend.user.UserRepository;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Change and reset passwords (owner: Hagar).
 *   POST /api/auth/change-password                      (logged in) {"currentPassword":"..","newPassword":".."}
 *   POST /api/auth/password-reset-requests              (no login)  {"username":"nurse"} – clinic staff and resort
 *        employees only. Hotel guests never wait for an approval (Dec 2026): they get a code by e-mail
 *        (ForgotPasswordController), or, without e-mail, a new password from the reception in person.
 *   GET  /api/auth/password-reset-requests              doctor: staff accounts (doctor / nurse) only
 *   POST /api/auth/password-reset-requests/{id}/reset   doctor: gives a temporary 6-digit password (shown once)
 *   GET  /api/hotel/password-requests                   hotel: resort employees
 *   POST /api/hotel/password-requests/{id}/reset        hotel: same, for those accounts
 *   POST /api/hotel/password-requests/{id}/reject       hotel: the request is closed, nothing changes
 *   POST /api/room/guests/{stayId}/identity/forgot      (room login) {"dateOfBirth":"..","document":".."} – one guest
 *        forgot their personal PIN. If the details match and an e-mail is on record, the old PIN is cleared and a
 *        single-use code goes to that e-mail at once (no approval). Without e-mail: the reception, in person
 *        (POST /api/hotel/guests/{stayId}/pin-code).
 */
@RestController
public class PasswordController {

    public record ChangePasswordRequest(@NotBlank String currentPassword,
                                        @NotBlank @Size(min = 4, max = 64, message = "The new password needs at least 4 characters") String newPassword) {
    }

    public record ResetRequestBody(@NotBlank String username) {
    }

    /**
     * identityChecked: a room guest's phone number and check-in date matched the hotel's record.
     * phone: the number on record – the nurse calls THIS number to give the temporary password.
     */
    public record ResetRequestDto(Long id, String username, String name, String role, LocalDateTime requestedAt,
                                  boolean identityChecked, String phone, String type) {
    }

    public record ForgotPinBody(LocalDate dateOfBirth, @Size(max = 40) String document) {
    }

    private ResetRequestDto toDto(PasswordResetRequest r) {
        User u = r.getUser();
        if (r.isPinReset()) { // one guest: their own name and phone (checked at the request: date of birth + passport / ID)
            GuestStay guest = stayOf(r);
            return new ResetRequestDto(r.getId(), u.getUsername().toUpperCase(), guest == null ? null : guest.getFullName(),
                    "patient", r.getRequestedAt(), true, guest == null ? null : guest.getPhone(), r.getRequestType());
        }
        String phone = u.getPhoneNumber() != null ? u.getPhoneNumber()
                : u.getPatientId() != null ? patients.findById(u.getPatientId()).map(p -> p.getPhone()).orElse(null)
                : stays.inRoom(u).stream().map(GuestStay::getPhone).filter(java.util.Objects::nonNull).findFirst().orElse(null);
        return new ResetRequestDto(r.getId(), u.isRoomAccount() ? u.getUsername().toUpperCase() : u.getUsername(),
                u.getFullName(), u.getRole().name().toLowerCase(), r.getRequestedAt(), u.isRoomAccount(), phone,
                r.getRequestType());
    }

    private GuestStay stayOf(PasswordResetRequest r) {
        return r.getGuestStayId() == null ? null : stays.inRoom(r.getUser()).stream()
                .filter(s -> s.getId().equals(r.getGuestStayId())).findFirst().orElse(null);
    }

    /**
     * email / language: where the temporary password went; emailSent: false = the desk gives it in person.
     * PERSONAL_PIN_RESET: temporaryPassword is null; pinCode is filled ONLY when no e-mail went out (e-mail not set up,
     * or no address: handed over in person after an ID check) – otherwise the code goes privately to the guest.
     */
    public record ResetResult(String username, String name, String temporaryPassword, String email, String language,
                              boolean emailSent, String type, String pinCode) {
    }

    public record Message(String message) {
    }

    static final String REQUEST_SENT = "Your request was sent. Resort employees: the hotel reception gives you a new "
            + "password. Clinic staff: the doctor gives you a temporary password.";
    /** Room guests never wait for an approval: the e-mail code (ForgotPasswordController), or the desk in person. */
    static final String ROOM_USE_EMAIL = "Hotel guests: use \"Forgot password?\" on the Patient tab – a code comes by e-mail. "
            + "No e-mail at the hotel? Go to the reception with your passport / ID: they give you a new password at once.";
    static final String PIN_CODE_EMAILED = "A single-use code was sent to your e-mail. Use it with \"First time? Set your PIN\".";
    static final String PIN_AT_RECEPTION = "No e-mail of yours is on record. Please go to the hotel reception with your "
            + "passport / ID: they give you a new single-use PIN code at once.";

    private static final SecureRandom RANDOM = new SecureRandom();

    private final UserRepository users;
    private final PasswordResetRequestRepository requests;
    private final PasswordEncoder passwordEncoder;
    private final CurrentUserService currentUser;
    private final AccountFinder accounts;
    private final PatientRepository patients;
    private final StayService stays;
    private final com.resortclinic.backend.mail.EmailSender mail;
    private final com.resortclinic.backend.stay.RoomIdentityService identity;

    public PasswordController(UserRepository users, PasswordResetRequestRepository requests, PasswordEncoder passwordEncoder,
                              CurrentUserService currentUser, AccountFinder accounts, PatientRepository patients,
                              StayService stays, com.resortclinic.backend.mail.EmailSender mail,
                              com.resortclinic.backend.stay.RoomIdentityService identity) {
        this.identity = identity;
        this.mail = mail;
        this.stays = stays;
        this.users = users;
        this.patients = patients;
        this.accounts = accounts;
        this.requests = requests;
        this.passwordEncoder = passwordEncoder;
        this.currentUser = currentUser;
    }

    @PostMapping("/api/auth/change-password")
    @Transactional
    public UserDto changePassword(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ChangePasswordRequest r) {
        User me = currentUser.require(jwt);
        if (!passwordEncoder.matches(r.currentPassword(), me.getPasswordHash())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The current password is not correct.");
        }
        if (r.currentPassword().equals(r.newPassword())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a password different from the current one.");
        }
        me.changePassword(passwordEncoder.encode(r.newPassword()), false);
        return UserDto.from(users.save(me));
    }

    @PostMapping("/api/auth/password-reset-requests")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Transactional
    public Message requestReset(@Valid @RequestBody ResetRequestBody r) {
        var account = accounts.find(r.username()).filter(u -> u.canLogIn(LocalDate.now())); // empty rooms cannot be reset
        if (account.map(User::isRoomAccount).orElse(false) || ROOM_ID.matcher(r.username().trim()).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ROOM_USE_EMAIL);
        }
        account.filter(u -> !requests.existsByUserIdAndStatusAndRequestType(u.getId(), PasswordResetRequest.PENDING,
                        PasswordResetRequest.ROOM_PASSWORD_RESET))
                .ifPresent(u -> requests.save(new PasswordResetRequest(u)));
        return new Message(REQUEST_SENT);
    }

    /** "SR-214", "sr214", "SR 214" – a hotel room, occupied or not. */
    private static final java.util.regex.Pattern ROOM_ID = java.util.regex.Pattern.compile("(?i)^[a-z]{2}[- ]?\\d{2,4}$");

    @PostMapping("/api/room/guests/{stayId}/identity/forgot")
    @PreAuthorize("hasRole('PATIENT')")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Transactional(noRollbackFor = ResponseStatusException.class)
    public Message forgotPin(@AuthenticationPrincipal Jwt jwt, @PathVariable Long stayId, @Valid @RequestBody ForgotPinBody r) {
        User room = currentUser.require(jwt);
        if (!room.isRoomAccount()) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This is not a room login.");
        GuestStay guest = identity.checkForgotPin(room, stayId, r.dateOfBirth(), r.document());
        // no approval: date of birth + passport / ID matched, and the code goes only to the e-mail saved at check-in
        if (guest.getEmail() == null || !mail.isConfigured()) return new Message(PIN_AT_RECEPTION);
        String code = identity.resetByReception(guest.getId());
        mail.sendPinCode(guest.getEmail(), guest.getLanguage(), guest.getFullName(), code);
        return new Message(PIN_CODE_EMAILED);
    }

    @PostMapping("/api/hotel/password-requests/{id}/reject")
    @PreAuthorize("hasRole('HOTEL')")
    @Transactional
    public Message hotelReject(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        User me = currentUser.require(jwt);
        PasswordResetRequest request = requests.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Request not found."));
        if (!PasswordResetRequest.PENDING.equals(request.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This request was already handled.");
        }
        if (!hotelMayReset(me.getHotelCode(), request.getUser())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This request belongs to another hotel or to clinic staff.");
        }
        request.reject(me.getId());
        return new Message("Request rejected – nothing was changed.");
    }

    @GetMapping("/api/auth/password-reset-requests")
    @PreAuthorize("hasRole('DOCTOR')")
    @Transactional(readOnly = true)
    public List<ResetRequestDto> pending() {
        return pendingFor(PasswordController::isStaffAccount);
    }

    @PostMapping("/api/auth/password-reset-requests/{id}/reset")
    @PreAuthorize("hasRole('DOCTOR')")
    @Transactional(noRollbackFor = ResponseStatusException.class) // a request of a guest who left stays closed
    public ResetResult reset(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        return resetFor(currentUser.require(jwt), id, PasswordController::isStaffAccount,
                "Guest and employee passwords are reset by the hotel reception.");
    }

    @GetMapping("/api/hotel/password-requests")
    @PreAuthorize("hasRole('HOTEL')")
    @Transactional(readOnly = true)
    public List<ResetRequestDto> hotelPending(@AuthenticationPrincipal Jwt jwt) {
        String code = currentUser.require(jwt).getHotelCode();
        return pendingFor(account -> hotelMayReset(code, account));
    }

    @PostMapping("/api/hotel/password-requests/{id}/reset")
    @PreAuthorize("hasRole('HOTEL')")
    @Transactional(noRollbackFor = ResponseStatusException.class)
    public ResetResult hotelReset(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        User me = currentUser.require(jwt);
        return resetFor(me, id, account -> hotelMayReset(me.getHotelCode(), account),
                "This request belongs to another hotel or to clinic staff.");
    }

    private List<ResetRequestDto> pendingFor(java.util.function.Predicate<User> allowed) {
        return requests.findByStatusOrderByRequestedAtAsc(PasswordResetRequest.PENDING).stream()
                .filter(r -> allowed.test(r.getUser()))
                .map(this::toDto)
                .toList();
    }

    private ResetResult resetFor(User me, Long id, java.util.function.Predicate<User> allowed, String forbidden) {
        PasswordResetRequest request = requests.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Request not found."));
        if (!PasswordResetRequest.PENDING.equals(request.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This request was already handled.");
        }
        User account = request.getUser();
        if (!allowed.test(account)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, forbidden);
        }
        if (!account.canLogIn(LocalDate.now()) || (request.isPinReset() && stayOf(request) == null)) { // left meanwhile
            request.resolve(null);
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This guest has checked out – the request was closed.");
        }
        if (request.isPinReset()) {
            // only this guest's PIN: the room password and the other guests stay as they are
            GuestStay guest = stayOf(request);
            String code = identity.resetByReception(guest.getId());
            request.resolve(me.getId());
            boolean sent = mail.sendPinCode(guest.getEmail(), guest.getLanguage(), guest.getFullName(), code);
            return new ResetResult(account.getUsername().toUpperCase(), guest.getFullName(), null, guest.getEmail(),
                    guest.getLanguage(), sent, request.getRequestType(), sent ? null : code);
        }
        String temporary = String.format("%06d", RANDOM.nextInt(1_000_000));
        account.changePassword(passwordEncoder.encode(temporary), true);
        users.save(account);
        request.resolve(me.getId());
        String username = account.isRoomAccount() ? account.getUsername().toUpperCase() : account.getUsername();
        GuestStay main = account.isRoomAccount()
                ? stays.inRoom(account).stream().filter(s -> s.getEmail() != null).findFirst().orElse(null) : null;
        String email = main == null ? null : main.getEmail();
        String language = account.isRoomAccount()
                ? stays.inRoom(account).stream().map(GuestStay::getLanguage).filter(java.util.Objects::nonNull).findFirst().orElse(null)
                : null;
        // clinic staff get their password from the doctor in person – e-mail only for room guests with an address
        boolean byEmail = mail.sendPassword(email, language, username, temporary);
        return new ResetResult(username, account.getFullName(), temporary, email, language, byEmail,
                request.getRequestType(), null);
    }

    /** The doctor resets the clinic staff (doctor / nurse) – the hotel resets everything else. */
    static boolean isStaffAccount(User account) {
        return account.getRole() == Role.DOCTOR || account.getRole() == Role.NURSE;
    }

    /**
     * The hotel resets guests and resort employees (role PATIENT). A reception only its own hotel's rooms
     * (room "SR-214" → hotel code "SR"); the central system (no code) every room. Employees: every hotel account.
     */
    static boolean hotelMayReset(String hotelCode, User account) {
        if (account.getRole() != Role.PATIENT) return false;
        if (!account.isRoomAccount() || hotelCode == null) return true;
        return account.getUsername().toUpperCase().startsWith(hotelCode.toUpperCase() + "-");
    }
}
