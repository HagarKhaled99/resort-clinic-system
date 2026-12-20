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

import com.resortclinic.backend.user.CurrentUserService;
import com.resortclinic.backend.user.Role;
import com.resortclinic.backend.user.User;
import com.resortclinic.backend.user.UserRepository;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Change and reset passwords (owner: Hagar). The clinic has no e-mail server, so a reset goes through the staff:
 *   POST /api/auth/change-password                      (logged in) {"currentPassword":"..","newPassword":".."}
 *   POST /api/auth/password-reset-requests              (no login)  {"username":"nurse"}, {"username":"SR-214"} or the guest's name
 *   GET  /api/auth/password-reset-requests              doctor: every request · nurse: patient/room accounts only
 *   POST /api/auth/password-reset-requests/{id}/reset   gives a temporary 6-digit password (shown once)
 */
@RestController
public class PasswordController {

    public record ChangePasswordRequest(@NotBlank String currentPassword,
                                        @NotBlank @Size(min = 4, max = 64, message = "The new password needs at least 4 characters") String newPassword) {
    }

    public record ResetRequestBody(@NotBlank String username) {
    }

    public record ResetRequestDto(Long id, String username, String name, String role, LocalDateTime requestedAt) {
        static ResetRequestDto from(PasswordResetRequest r) {
            User u = r.getUser();
            return new ResetRequestDto(r.getId(), u.isRoomAccount() ? u.getUsername().toUpperCase() : u.getUsername(),
                    u.getFullName(), u.getRole().name().toLowerCase(), r.getRequestedAt());
        }
    }

    public record ResetResult(String username, String name, String temporaryPassword) {
    }

    public record Message(String message) {
    }

    /** Same answer whether the account exists or not, so nobody can find out which usernames exist. */
    static final String REQUEST_SENT = "Your request was sent to the clinic. Staff: the doctor gives you a temporary password. "
            + "Guests: the nurse on duty gives you a new room password.";

    private static final SecureRandom RANDOM = new SecureRandom();

    private final UserRepository users;
    private final PasswordResetRequestRepository requests;
    private final PasswordEncoder passwordEncoder;
    private final CurrentUserService currentUser;
    private final AccountFinder accounts;

    public PasswordController(UserRepository users, PasswordResetRequestRepository requests,
                              PasswordEncoder passwordEncoder, CurrentUserService currentUser, AccountFinder accounts) {
        this.users = users;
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
        accounts.find(r.username())
                .filter(u -> u.canLogIn(LocalDate.now()))                  // empty rooms cannot be reset
                .filter(u -> !requests.existsByUserIdAndStatus(u.getId(), PasswordResetRequest.PENDING))
                .ifPresent(u -> requests.save(new PasswordResetRequest(u)));
        return new Message(REQUEST_SENT);
    }

    @GetMapping("/api/auth/password-reset-requests")
    @PreAuthorize("hasAnyRole('DOCTOR','NURSE')")
    @Transactional(readOnly = true)
    public List<ResetRequestDto> pending(@AuthenticationPrincipal Jwt jwt) {
        User me = currentUser.require(jwt);
        return requests.findByStatusOrderByRequestedAtAsc(PasswordResetRequest.PENDING).stream()
                .filter(r -> mayReset(me, r.getUser()))
                .map(ResetRequestDto::from)
                .toList();
    }

    @PostMapping("/api/auth/password-reset-requests/{id}/reset")
    @PreAuthorize("hasAnyRole('DOCTOR','NURSE')")
    @Transactional
    public ResetResult reset(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        User me = currentUser.require(jwt);
        PasswordResetRequest request = requests.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Request not found."));
        if (!PasswordResetRequest.PENDING.equals(request.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This request was already handled.");
        }
        User account = request.getUser();
        if (!mayReset(me, account)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the doctor can reset a staff password.");
        }
        String temporary = String.format("%06d", RANDOM.nextInt(1_000_000));
        account.changePassword(passwordEncoder.encode(temporary), true);
        users.save(account);
        request.resolve(me.getId());
        String username = account.isRoomAccount() ? account.getUsername().toUpperCase() : account.getUsername();
        return new ResetResult(username, account.getFullName(), temporary);
    }

    /** The doctor resets every account; the nurse only patient (room / phone) accounts. */
    private static boolean mayReset(User staff, User account) {
        return staff.getRole() == Role.DOCTOR || account.getRole() == Role.PATIENT;
    }
}
