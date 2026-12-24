package com.resortclinic.backend.auth;

import com.resortclinic.backend.user.User;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * The shared demo logins shown on the login page (DEMO_ACCOUNTS on Render, e.g. "doctor,nurse,sr-214,hotel").
 * Their password can not be changed or reset, so the demo always works with the password shown there.
 * Empty (the default) = no locked accounts, as in a real clinic.
 */
@Component
public class DemoAccounts {

    static final String LOCKED = "This is a shared demo account: its password stays as shown on the login page.";

    private final Set<String> usernames;

    public DemoAccounts(@Value("${app.demo-accounts:}") String list) {
        this.usernames = Arrays.stream(list.split(",")).map(s -> s.trim().toLowerCase())
                .filter(s -> !s.isEmpty()).collect(Collectors.toSet());
    }

    public boolean isLocked(User user) {
        return user != null && usernames.contains(user.getUsername().toLowerCase());
    }

    public void requireChangeable(User user) {
        if (isLocked(user)) throw new ResponseStatusException(HttpStatus.FORBIDDEN, LOCKED);
    }
}
