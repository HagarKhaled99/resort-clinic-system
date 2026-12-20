package com.resortclinic.backend.auth;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.resortclinic.backend.patient.Patient;
import com.resortclinic.backend.patient.PatientService;
import com.resortclinic.backend.user.Role;
import com.resortclinic.backend.user.User;
import com.resortclinic.backend.user.UserRepository;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Room-based guest login (doctor's feedback, P1). Nurse or doctor:
 *   GET  /api/auth/room-accounts                       every room, who is checked in, until when
 *   POST /api/auth/room-accounts/{roomId}/check-in     {"patientId":1, "password":"optional", "checkOutDate":"2026-12-09"}
 *   POST /api/auth/room-accounts/{roomId}/check-out
 * The guest then logs in on the Patient tab with the room ID (e.g. SR-214) and the password.
 */
@RestController
public class RoomAccountController {

    public record RoomDto(String roomId, boolean occupied, Long patientId, String guestName, LocalDate checkOutDate) {
        static RoomDto from(User u) {
            boolean occupied = u.getPatientId() != null && u.canLogIn(LocalDate.now());
            return new RoomDto(u.getUsername().toUpperCase(), occupied, occupied ? u.getPatientId() : null,
                    occupied ? u.getFullName() : null, occupied ? u.getCheckOutDate() : null);
        }
    }

    public record CheckInRequest(@NotNull Long patientId,
                                 @Size(min = 4, max = 64, message = "The password needs at least 4 characters") String password,
                                 @NotNull LocalDate checkOutDate) {
    }

    /** temporaryPassword is only filled when the clinic generated it (no password given at the desk). */
    public record CheckInResult(String roomId, String guestName, LocalDate checkOutDate, String temporaryPassword) {
    }

    private static final SecureRandom RANDOM = new SecureRandom();

    private final UserRepository users;
    private final PatientService patients;
    private final PasswordEncoder passwordEncoder;

    public RoomAccountController(UserRepository users, PatientService patients, PasswordEncoder passwordEncoder) {
        this.users = users;
        this.patients = patients;
        this.passwordEncoder = passwordEncoder;
    }

    @GetMapping("/api/auth/room-accounts")
    @PreAuthorize("hasAnyRole('DOCTOR','NURSE')")
    @Transactional(readOnly = true)
    public List<RoomDto> rooms() {
        return users.findByRoleAndPhoneNumberIsNullOrderByUsername(Role.PATIENT).stream().map(RoomDto::from).toList();
    }

    @PostMapping("/api/auth/room-accounts/{roomId}/check-in")
    @PreAuthorize("hasAnyRole('DOCTOR','NURSE')")
    @Transactional
    public CheckInResult checkIn(@PathVariable String roomId, @Valid @RequestBody CheckInRequest r) {
        User room = room(roomId);
        LocalDate today = LocalDate.now();
        if (room.getPatientId() != null && room.canLogIn(today)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Room " + roomId.toUpperCase() + " is occupied – check the previous guest out first.");
        }
        if (r.checkOutDate().isBefore(today)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The check-out date is in the past.");
        }
        Patient guest = patients.get(r.patientId());
        users.findByPatientId(guest.getId())
                .filter(u -> u.isRoomAccount() && u.canLogIn(today))
                .ifPresent(u -> {
                    throw new ResponseStatusException(HttpStatus.CONFLICT,
                            guest.getFullName() + " is already checked in to room " + u.getUsername().toUpperCase() + ".");
                });

        boolean generated = r.password() == null || r.password().isBlank();
        String password = generated ? String.format("%06d", RANDOM.nextInt(1_000_000)) : r.password();
        room.checkIn(guest.getId(), guest.getFullName(), passwordEncoder.encode(password), r.checkOutDate());
        users.save(room);
        return new CheckInResult(room.getUsername().toUpperCase(), guest.getFullName(), r.checkOutDate(),
                generated ? password : null);
    }

    @PostMapping("/api/auth/room-accounts/{roomId}/check-out")
    @PreAuthorize("hasAnyRole('DOCTOR','NURSE')")
    @Transactional
    public RoomDto checkOut(@PathVariable String roomId) {
        User room = room(roomId);
        room.checkOut();
        return RoomDto.from(users.save(room));
    }

    private User room(String roomId) {
        return users.findByUsername(roomId.trim().toLowerCase())
                .filter(User::isRoomAccount)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown room " + roomId + "."));
    }
}
