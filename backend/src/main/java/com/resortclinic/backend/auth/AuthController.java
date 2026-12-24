package com.resortclinic.backend.auth;

import java.time.LocalDate;
import java.time.LocalDateTime;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.resortclinic.backend.user.User;
import com.resortclinic.backend.user.UserRepository;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final TokenService tokenService;
    private final AccountFinder accounts;

    public AuthController(UserRepository users, PasswordEncoder passwordEncoder, TokenService tokenService, AccountFinder accounts) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.tokenService = tokenService;
        this.accounts = accounts;
    }

    static final int MAX_FAILED_LOGINS = 5;
    static final int LOCK_MINUTES = 15;

    /**
     * POST /api/auth/login  {"username":"doctor","password":"1234","role":"doctor"}
     * Five wrong passwords in a row lock the account for 15 minutes (429), also across restarts; a correct password
     * resets the count. An unknown username gets the same answer as a wrong password.
     */
    @PostMapping("/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest request) {
        LocalDateTime now = LocalDateTime.now();
        User found = accounts.find(request.username()).orElse(null);
        if (found != null && found.loginLocked(now)) {
            long minutes = Math.max(1, java.time.Duration.between(now, found.getLoginLockedUntil()).toMinutes() + 1);
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "Too many wrong passwords. This account is locked – try again in " + minutes + " minutes.");
        }
        if (found == null || !passwordEncoder.matches(request.password(), found.getPasswordHash())) {
            if (found != null) {
                found.loginFailed(now, MAX_FAILED_LOGINS, LOCK_MINUTES);
                users.save(found);
            }
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Wrong username or password.");
        }
        User user = found;
        if (user.getFailedLogins() > 0 || user.getLoginLockedUntil() != null) {
            user.loginSucceeded();
            users.save(user);
        }

        if (!user.isRoomAccount() && !user.isActive()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                    "This account was deactivated. Please contact the hotel reception.");
        }
        if (!user.canLogIn(LocalDate.now())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                    "This room account is not active. The hotel reception opens it when you check in.");
        }
        if (request.role() != null && request.role() != user.getRole() && user.isRoomAccount()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "This is the room account of a hotel guest: choose the "
                    + "Patient tab and sign in with room " + user.getUsername().toUpperCase() + ".");
        }
        if (request.role() != null && request.role() != user.getRole()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                    "This account is not a " + request.role().name().toLowerCase() + " account.");
        }
        return new LoginResponse(tokenService.createToken(user, Boolean.TRUE.equals(request.remember())), UserDto.from(user));
    }

    /** GET /api/auth/me  (needs "Authorization: Bearer <token>") */
    @GetMapping("/me")
    public UserDto me(@AuthenticationPrincipal Jwt jwt) {
        return users.findByUsername(jwt.getSubject())
                .map(UserDto::from)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }
}
