package com.resortclinic.backend.auth;

import com.resortclinic.backend.user.User;

/** The user data we send to the frontend (never the password hash). patientId is only set for patients. */
public record UserDto(Long id, String name, String username, String role, Long patientId) {

    public static UserDto from(User user) {
        // role in lower case ("doctor" / "nurse" / "patient") to match the React app
        return new UserDto(user.getId(), user.getFullName(), user.getUsername(),
                user.getRole().name().toLowerCase(), user.getPatientId());
    }
}
