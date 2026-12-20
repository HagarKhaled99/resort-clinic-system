package com.resortclinic.backend.auth;

import java.time.LocalDate;
import java.util.Optional;

import org.springframework.stereotype.Component;

import com.resortclinic.backend.stay.GuestStayRepository;
import com.resortclinic.backend.user.User;
import com.resortclinic.backend.user.UserRepository;

/**
 * Finds the account a person means when they sign in or press "Forgot password?" (owner: Hagar):
 * a username, a room written as "SR-214", "sr 214" or "SR214", or a checked-in guest's own name
 * (guests often do not remember their room number). The frontend demo mode uses the same rules (auth.js).
 */
@Component
public class AccountFinder {

    private final UserRepository users;
    private final GuestStayRepository stays;

    public AccountFinder(UserRepository users, GuestStayRepository stays) {
        this.users = users;
        this.stays = stays;
    }

    public Optional<User> find(String typed) {
        String key = typed.trim().replaceAll("\\s+", " ").toLowerCase();
        String room = key.replaceAll("^([a-z]+)[\\s-]*(\\d+)$", "$1-$2");
        return users.findByUsername(key)
                .or(() -> users.findByUsername(room))
                // the own name of anybody checked in to a room now (several guests may share it)
                .or(() -> stays.findByCheckedOutAtIsNullOrderByRoomAsc().stream()
                        .filter(s -> s.getRoomAccountId() != null && s.getFullName() != null && s.getFullName().trim().replaceAll("\\s+", " ").equalsIgnoreCase(key))
                        .map(s -> users.findById(s.getRoomAccountId()))
                        .flatMap(Optional::stream)
                        .filter(u -> u.canLogIn(LocalDate.now()))
                        .findFirst());
    }
}
