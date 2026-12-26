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
        // a room login reads only with the person's own PIN – first time: they register at the clinic (or get a code there)
        String guests = mockMvc.perform(get("/api/room/guests").header("Authorization", token))
                .andExpect(jsonPath("$[0].name").value("Anna Müller")).andReturn().getResponse().getContentAsString();
        Long patient = jdbc.queryForObject("SELECT id FROM patients WHERE full_name = 'Anna Müller'", Long.class);
        mockMvc.perform(post("/api/patients/" + patient + "/room-link").header("Authorization", tokens.nurse())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"ref\":\"" + JsonPath.read(guests, "$[0].ref") + "\"}"))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/patients/me").header("Authorization", token)).andExpect(status().isForbidden());
        String code = JsonPath.read(mockMvc.perform(post("/api/patients/" + patient + "/pin-code").header("Authorization", tokens.nurse()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.code");
        String identity = JsonPath.read(mockMvc.perform(post("/api/room/guests/" + JsonPath.read(guests, "$[0].ref") + "/identity/setup")
                        .header("Authorization", token).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"%s\",\"dateOfBirth\":\"%s\",\"pin\":\"1357\"}".formatted(code,
                                jdbc.queryForObject("SELECT date_of_birth FROM patients WHERE id = ?", java.time.LocalDate.class, patient))))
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
