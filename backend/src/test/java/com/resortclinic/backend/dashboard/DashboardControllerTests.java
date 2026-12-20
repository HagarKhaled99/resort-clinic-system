package com.resortclinic.backend.dashboard;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.LocalTime;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import com.resortclinic.backend.followup.FollowUpService;
import com.resortclinic.backend.support.TestTokens;
import com.resortclinic.backend.user.Role;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestTokens.class)
@Transactional
class DashboardControllerTests {

    @Autowired private MockMvc mockMvc;
    @Autowired private TestTokens tokens;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private FollowUpService followUps;

    @Test
    void patientsDoNotSeeTheStaffDashboard() throws Exception {
        mockMvc.perform(get("/api/dashboard").header("Authorization", tokens.bearer("patient", "Anna", Role.PATIENT)))
                .andExpect(status().isForbidden());
    }
}
