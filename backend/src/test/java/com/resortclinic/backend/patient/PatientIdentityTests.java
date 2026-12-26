package com.resortclinic.backend.patient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;
import com.resortclinic.backend.support.TestTokens;

/** G1 duplicate detection (never merged on name + date of birth without a person deciding) and G4 deactivation. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestTokens.class)
@Transactional
class PatientIdentityTests {

    private static final String IVAN_AGAIN = """
            {"fullName":"Ivan  PETROV","passportNumber":"RU5550123","dateOfBirth":"1974-07-02","sex":"MALE","nationality":"Russian","patientType":"GUEST"}""";

    @Autowired private MockMvc mockMvc;
    @Autowired private TestTokens tokens;
    @Autowired private JdbcTemplate jdbc;

    private ResultActions register(String body, boolean confirmNewPerson) throws Exception {
        return mockMvc.perform(post("/api/patients").param("confirmNewPerson", String.valueOf(confirmNewPerson))
                .header("Authorization", tokens.nurse()).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void theSameNameAndBirthDateIsShownAsAPossibleDuplicateNotMerged() throws Exception {
        long before = jdbc.queryForObject("SELECT COUNT(*) FROM patients", Long.class);
        register(IVAN_AGAIN, false)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("POSSIBLE_DUPLICATE"))
                .andExpect(jsonPath("$.candidates[0].fullName").value("Ivan Petrov"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM patients", Long.class)).isEqualTo(before);

        // the nurse checked: a different person with the same name and birthday
        register(IVAN_AGAIN, true).andExpect(status().isCreated());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM patients", Long.class)).isEqualTo(before + 1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM patient_identity_reviews WHERE status = 'DIFFERENT'", Long.class))
                .isPositive();
    }

    @Test
    void aReviewIsDecidedOnlyByTheClinic() throws Exception {
        register(IVAN_AGAIN, true).andExpect(status().isCreated());
        mockMvc.perform(get("/api/patients/identity-reviews").header("Authorization", tokens.hotel())).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/patients/identity-reviews").header("Authorization", tokens.nurse())).andExpect(status().isOk());
    }

    private String employee(String phone) {
        return """
                {"person":{"fullName":"Omar Said","passportNumber":"EG8801234","dateOfBirth":"1988-01-01","sex":"MALE","nationality":"Egyptian","phone":"%s"},"housing":"Staff housing","room":"12"}"""
                .formatted(phone);
    }

    private ResultActions login(String username, String password) throws Exception {
        return mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"%s\",\"password\":\"%s\",\"role\":\"patient\"}".formatted(username, password)));
    }

    @Test
    void aFormerEmployeeIsDeactivatedButTheMedicalRecordIsKept() throws Exception {
        String body = mockMvc.perform(post("/api/hotel/employees").header("Authorization", tokens.hotel())
                        .contentType(MediaType.APPLICATION_JSON).content(employee("+20 1112223334")))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        Number employeeId = JsonPath.read(body, "$.employeeId");
        String password = JsonPath.read(body, "$.temporaryPassword");
        String token = "Bearer " + JsonPath.read(login("+201112223334", password).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.token");

        // the employee registers at the clinic themselves; the hotel does not know the clinic record
        String guests = mockMvc.perform(get("/api/room/guests").header("Authorization", token)).andReturn().getResponse().getContentAsString();
        long patientId = JsonPath.<Number>read(mockMvc.perform(post("/api/room/guests/" + JsonPath.read(guests, "$[0].ref") + "/register")
                        .header("Authorization", token).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dateOfBirth\":\"1988-01-01\",\"sex\":\"MALE\",\"nationality\":\"Egyptian\",\"phone\":\"+20 1112223334\",\"passportNumber\":\"EG8801234\",\"pin\":\"1590\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.patientId").longValue();

        mockMvc.perform(post("/api/hotel/employees/" + employeeId + "/deactivate").header("Authorization", tokens.nurse())
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Left the resort\"}")).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/hotel/employees/" + employeeId + "/deactivate").header("Authorization", tokens.hotel())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Left the resort\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        login("+201112223334", password).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/patients/me").header("Authorization", token)).andExpect(status().isUnauthorized()); // old token
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM patients WHERE id = ?", Long.class, patientId)).isEqualTo(1);
        mockMvc.perform(get("/api/patients/" + patientId).header("Authorization", tokens.nurse()))
                .andExpect(jsonPath("$.fullName").value("Omar Said"));

        mockMvc.perform(post("/api/hotel/employees/" + employeeId + "/reactivate").header("Authorization", tokens.hotel()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.active").value(true));
        login("+201112223334", password).andExpect(status().isOk());
        assertThat(LocalDate.now()).isNotNull();
    }
}
