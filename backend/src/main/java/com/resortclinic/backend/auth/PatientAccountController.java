package com.resortclinic.backend.auth;

import java.security.SecureRandom;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.resortclinic.backend.patient.Patient;
import com.resortclinic.backend.patient.PatientService;
import com.resortclinic.backend.user.User;
import com.resortclinic.backend.user.UserRepository;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

/**
 * POST /api/auth/patient-accounts {"patientId": 4}   (nurse or doctor)
 * Creates the limited patient account at registration: username = phone number (without spaces),
 * plus a temporary 6-digit password that the nurse gives to the patient. No public sign-up exists.
 */
@RestController
public class PatientAccountController {

    public record CreateRequest(@NotNull Long patientId) {
    }

    public record CreatedAccount(String username, String temporaryPassword) {
    }

    private static final SecureRandom RANDOM = new SecureRandom();

    private final UserRepository users;
    private final PatientService patients;
    private final PasswordEncoder passwordEncoder;

    public PatientAccountController(UserRepository users, PatientService patients, PasswordEncoder passwordEncoder) {
        this.users = users;
        this.patients = patients;
        this.passwordEncoder = passwordEncoder;
    }

    @PostMapping("/api/auth/patient-accounts")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('DOCTOR','NURSE')")
    @Transactional
    public CreatedAccount create(@Valid @RequestBody CreateRequest request) {
        Patient patient = patients.get(request.patientId());
        if (patient.getPhone() == null || patient.getPhone().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The patient needs a phone number first.");
        }
        if (users.findByPatientId(patient.getId()).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This patient already has an account.");
        }
        String username = patient.getPhone().replace(" ", "");
        if (users.existsByUsername(username)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "An account with this phone number already exists.");
        }
        String password = String.format("%06d", RANDOM.nextInt(1_000_000));
        users.save(User.patientAccount(patient.getFullName(), username, passwordEncoder.encode(password), patient.getId()));
        return new CreatedAccount(username, password);
    }
}
