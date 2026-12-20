package com.resortclinic.backend.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.EntityManager;

/** TC-15: five wrong passwords lock the account for 15 minutes (stored in the database); other accounts keep working. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class LoginLockoutTests {

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EntityManager entityManager;

    private ResultActions login(String username, String password, String role) throws Exception {
        return mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"%s\",\"password\":\"%s\",\"role\":\"%s\"}".formatted(username, password, role)));
    }

    @Test
    void fiveWrongPasswordsLockTheAccountButNotOthers() throws Exception {
        login("nurse", "wrong", "nurse").andExpect(status().isUnauthorized());
        login("nurse", "1234", "nurse").andExpect(status().isOk());          // a correct password resets the count
        for (int i = 0; i < 5; i++) login("nurse", "wrong", "nurse").andExpect(status().isUnauthorized());

        login("nurse", "1234", "nurse").andExpect(status().isTooManyRequests()); // locked, even with the right password
        login("doctor", "1234", "doctor").andExpect(status().isOk());             // other staff unaffected
        login("nobody-here", "wrong", "nurse").andExpect(status().isUnauthorized()); // unknown name: same answer as before
        entityManager.flush();
        Timestamp until = jdbc.queryForObject("SELECT login_locked_until FROM users WHERE username = 'nurse'", Timestamp.class);
        assertThat(until.toLocalDateTime()).isAfter(LocalDateTime.now().plusMinutes(14)); // kept in the database

        // the lock ends after 15 minutes; then the right password works and clears it
        jdbc.update("UPDATE users SET login_locked_until = ? WHERE username = 'nurse'",
                Timestamp.valueOf(LocalDateTime.now().minusMinutes(1)));
        entityManager.clear();
        login("nurse", "1234", "nurse").andExpect(status().isOk());
        entityManager.flush();
        assertThat(jdbc.queryForObject("SELECT failed_logins FROM users WHERE username = 'nurse'", Integer.class)).isZero();
    }
}
