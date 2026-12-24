package com.resortclinic.backend.auth;

import com.resortclinic.backend.user.Role;

import jakarta.validation.constraints.NotBlank;

/**
 * What the login page sends. "role" is the Doctor / Nurse / Patient tab that was chosen (optional).
 * remember: "Keep me signed in on this device" – only for doctor and nurse, on their own phone (30 days).
 */
public record LoginRequest(
        @NotBlank String username,
        @NotBlank String password,
        Role role,
        Boolean remember) {
}
