package com.resortclinic.backend.auth;

import com.resortclinic.backend.user.User;

/**
 * The user data we send to the frontend (never the password hash). patientId is only set for patients.
 * mustChangePassword = true after the clinic reset the password: the app asks for a new one first.
 * roomId ("SR-214") is only set for a room login: the app then loads the people in the room (V20).
 */
public record UserDto(Long id, String name, String username, String role, Long patientId, boolean mustChangePassword, String hotelCode,
                      String roomId) {

    public static UserDto from(User user) {
        // role in lower case ("doctor" / "nurse" / "patient") to match the React app
        return new UserDto(user.getId(), user.getFullName(), user.getUsername(),
                user.getRole().name().toLowerCase(), user.getPatientId(), user.isMustChangePassword(),
                user.getHotelCode(), user.isRoomAccount() ? user.getUsername().toUpperCase() : null);
    }
}
