package com.resortclinic.backend.auth;

import java.util.List;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.LocalDateTime;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.resortclinic.backend.mail.EmailSender;
import com.resortclinic.backend.stay.GuestStay;
import com.resortclinic.backend.stay.StayService;
import com.resortclinic.backend.user.User;
import com.resortclinic.backend.user.UserRepository;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Forgot password for room guests, by e-mail – no visit to the reception (owner: Hagar, Dec 2026). No login needed:
 *   POST /api/auth/forgot-password          {"roomId":"SR-214","dateOfBirth":"1992-03-14","document":"C01X00T47"}
 *        Room + date of birth + passport / ID (or the phone given to the hotel) must belong to ONE guest staying in the
 *        room now. Then a 6-digit code goes to the e-mail the hotel saved at check-in – never to an address typed here,
 *        so knowing someone's details is not enough: the code lands in their own inbox.
 *        The answer is the same whether the details matched or not (nobody learns who stays in which room).
 *   POST /api/auth/forgot-password/confirm  {"roomId":"SR-214","code":"123456","newPassword":"…"}
 *        The code: hash only, 10 minutes, 5 tries, single use, at most 3 codes an hour. Afterwards an e-mail tells the
 *        guest the password was changed. A guest without an e-mail asks the reception (Forgot-password request).
 */
@RestController
public class ForgotPasswordController {

    public record CodeRequest(@NotBlank String roomId, @NotNull LocalDate dateOfBirth, @NotBlank @Size(max = 40) String document) {
    }

    public record ConfirmRequest(@NotBlank String roomId, @NotBlank @Size(max = 6) String code,
                                 @NotBlank @Size(min = 4, max = 64, message = "The new password needs at least 4 characters") String newPassword) {
    }

    public record Message(String message) {
    }

    static final String CODE_SENT = "If the details match a guest of this room with an e-mail on record, a 6-digit code "
            + "was sent there. It works for 10 minutes. No e-mail? Please ask the hotel reception.";
    static final String WRONG_CODE = "The code is wrong or has expired. Ask for a new code.";
    static final String NOT_SET_UP = "E-mail is not set up yet – please ask the hotel reception for a new password.";
    static final String NOT_SENT = "The e-mail could not be sent right now. Please try again in a few minutes, or ask the hotel reception.";
    static final String CHANGED = "Your password was changed. You can sign in now.";
    static final int CODES_PER_HOUR = 3;

    private static final SecureRandom RANDOM = new SecureRandom();

    @org.springframework.beans.factory.annotation.Autowired private DemoAccounts demo; // the login-page demo logins stay as they are
    private final AccountFinder accounts;
    private final StayService stays;
    private final LoginCodeRepository codes;
    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final EmailSender mail;

    public ForgotPasswordController(AccountFinder accounts, StayService stays, LoginCodeRepository codes,
                                    UserRepository users, PasswordEncoder passwordEncoder, EmailSender mail) {
        this.accounts = accounts;
        this.stays = stays;
        this.codes = codes;
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.mail = mail;
    }

    @PostMapping("/api/auth/forgot-password")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Transactional
    public Message sendCode(@Valid @RequestBody CodeRequest r) {
        if (!mail.isConfigured()) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, NOT_SET_UP);
        LocalDateTime now = LocalDateTime.now();
        User room = room(r.roomId());
        if (room == null) return new Message(CODE_SENT);
        demo.requireChangeable(room);
        List<GuestStay> inRoom = stays.inRoom(room);
        GuestStay guest = inRoom.stream().filter(s -> s.detailsMatch(r.dateOfBirth(), r.document()))
                .findFirst().orElse(null);
        String to = guest == null ? null : GuestStay.emailFor(guest, inRoom); // own, or a family member's in the room
        if (to == null || codes.countByUserIdAndCreatedAtAfter(room.getId(), now.minusHours(1)) >= CODES_PER_HOUR) {
            return new Message(CODE_SENT);
        }
        codes.findByUserIdAndUsedAtIsNull(room.getId()).forEach(old -> old.use(now)); // only the newest code works
        String code = String.format("%06d", RANDOM.nextInt(1_000_000));
        codes.save(new LoginCode(room.getId(), guest.getId(), passwordEncoder.encode(code), now));
        // never "a code was sent" when it was not; the exception also takes the new code back, so it does not count as a try
        if (!mail.sendResetCode(to, room.getUsername().toUpperCase(), code)) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, NOT_SENT);
        return new Message(CODE_SENT);
    }

    @PostMapping("/api/auth/forgot-password/confirm")
    @Transactional(noRollbackFor = ResponseStatusException.class) // a wrong try is counted
    public Message confirm(@Valid @RequestBody ConfirmRequest r) {
        LocalDateTime now = LocalDateTime.now();
        User room = room(r.roomId());
        LoginCode code = room == null ? null
                : codes.findFirstByUserIdAndUsedAtIsNullOrderByCreatedAtDesc(room.getId()).orElse(null);
        if (code == null || !code.isUsable(now)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, WRONG_CODE);
        if (!passwordEncoder.matches(r.code().trim(), code.getCodeHash())) {
            code.wrongTry();
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, WRONG_CODE);
        }
        demo.requireChangeable(room);
        code.use(now);
        room.changePassword(passwordEncoder.encode(r.newPassword()), false);
        users.save(room);
        List<GuestStay> inRoom = stays.inRoom(room);
        inRoom.stream().filter(s -> s.getId().equals(code.getGuestStayId())).findFirst()
                .map(s -> GuestStay.emailFor(s, inRoom))
                .ifPresent(to -> mail.sendPasswordChanged(to, room.getUsername().toUpperCase()));
        return new Message(CHANGED);
    }

    /** Only an occupied room login (staff passwords are reset by the doctor). */
    private User room(String roomId) {
        return accounts.find(roomId).filter(User::isRoomAccount).filter(u -> u.canLogIn(LocalDate.now())).orElse(null);
    }
}
