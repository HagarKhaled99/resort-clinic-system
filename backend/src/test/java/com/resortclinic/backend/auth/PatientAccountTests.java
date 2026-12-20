package com.resortclinic.backend.auth;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;
import com.resortclinic.backend.support.TestTokens;

/** The Patient role (TA comment 1): demo patient login and limited access (accounts are made by the hotel: hotel/HotelConnectionTests). */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestTokens.class)
@Transactional
class PatientAccountTests {

    @Autowired private MockMvc mockMvc;
    @Autowired private jakarta.persistence.EntityManager setupEm;
    @Autowired private TestTokens tokens;
    @Autowired private JdbcTemplate jdbc;

    private String login(String username, String password) throws Exception {
        String body = mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"password\":\"%s\",\"role\":\"patient\"}".formatted(username, password)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.role").value("patient"))
                .andExpect(jsonPath("$.user.role").value("patient"))
                .andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(body, "$.token");
    }

    @Test
    void demoRoomAccountLogsInAndSeesOnlyOwnRecord() throws Exception {
        String token = login("sr-214", "1234");
        // G2: a room login reads only with the person's own PIN (first time: date of birth + passport / phone)
        mockMvc.perform(get("/api/patients/me").header("Authorization", token)).andExpect(status().isForbidden());
        var stay = jdbc.queryForMap("SELECT s.id, s.date_of_birth, s.passport_number, s.phone FROM guest_stays s "
                + "JOIN users u ON u.id = s.room_account_id WHERE u.username = 'sr-214' AND s.checked_out_at IS NULL");
        Object document = stay.get("passport_number") != null ? stay.get("passport_number") : stay.get("phone");
        com.resortclinic.backend.SetupCodes.give(jdbc, setupEm, stay.get("id"));
        String identity = JsonPath.read(mockMvc.perform(post("/api/room/guests/" + stay.get("id") + "/identity/setup")
                        .header("Authorization", token).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"setupCode\":\"DEMO2468\",\"dateOfBirth\":\"%s\",\"document\":\"%s\",\"pin\":\"1357\"}".formatted(stay.get("date_of_birth"), document)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.token");
        mockMvc.perform(get("/api/patients/me").header("Authorization", token).header("X-Identity-Token", identity))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Anna Müller"));
        mockMvc.perform(get("/api/patients").header("Authorization", token))
                .andExpect(status().isForbidden());
    }

    @Test
    void patientCannotUseTheStaffTab() throws Exception {
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"sr-214\",\"password\":\"1234\",\"role\":\"nurse\"}"))
                .andExpect(status().isUnauthorized());
    }
}
