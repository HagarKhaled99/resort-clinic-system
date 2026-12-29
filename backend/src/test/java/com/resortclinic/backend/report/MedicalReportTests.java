package com.resortclinic.backend.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

import org.junit.jupiter.api.BeforeEach;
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

/** The report covers the stay, grows with every visit, and only the doctor can open it. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestTokens.class)
@Transactional
class MedicalReportTests {

    @Autowired private MockMvc mvc;
    @Autowired private TestTokens tokens;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private jakarta.persistence.EntityManager em;

    private int patient;

    @BeforeEach
    void aPatient() throws Exception {
        String body = mvc.perform(post("/api/patients").header("Authorization", tokens.nurse()).contentType(MediaType.APPLICATION_JSON).content("""
                {"fullName":"Rita <Test> Sample","dateOfBirth":"1980-05-04","sex":"FEMALE","nationality":"Italian","patientType":"GUEST",
                 "placeOfStay":"Coral Bay Hotel","room":"204","passportNumber":"RT12345","arrivalDate":"%s","departureDate":"%s"}"""
                .formatted(LocalDate.now().minusDays(2), LocalDate.now().plusDays(5)))).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        patient = JsonPath.read(body, "$.id");
    }

    private int visit(String complaint, String management) throws Exception {
        String body = mvc.perform(post("/api/encounters").header("Authorization", tokens.doctor()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"patientId\":%d,\"mainComplaints\":[\"%s\"],\"notes\":\"Management: %s\"}".formatted(patient, complaint, management)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.classification").value("Other"))
                .andExpect(jsonPath("$.diagnosis").value("")).andReturn().getResponse().getContentAsString();
        em.flush();
        em.clear();
        return JsonPath.read(body, "$.id");
    }

    private String report() throws Exception {
        return mvc.perform(get("/api/patients/" + patient + "/medical-report/html").header("Authorization", tokens.doctor()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    @Test
    void everyVisitWithOnlyComplaintAndManagementIsAddedToTheReport() throws Exception {
        assertThat(report()).contains("Medical report", "Rita &lt;Test&gt; Sample", "Coral Bay Hotel, Room 204", "No visit to the clinic during this stay");
        visit("Ear ache", "Refused investigation");
        assertThat(report()).contains("Visit 1", "Ear ache", "Refused investigation").doesNotContain("Visit 2", "No visit to the clinic", "Diagnosis<");
        visit("Sore throat", "Treated and discharged");
        assertThat(report()).contains("Visit 1", "Visit 2", "Sore throat");
        byte[] pdf = mvc.perform(get("/api/patients/" + patient + "/medical-report/pdf").header("Authorization", tokens.doctor()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        assertThat(new String(pdf, 0, 5, StandardCharsets.ISO_8859_1)).isEqualTo("%PDF-");
        java.nio.file.Files.write(java.nio.file.Path.of("target/sample-medical-report.pdf"), pdf);
    }

    @Test
    void aVisitOutsideTheStayIsLeftOutButMentioned() throws Exception {
        int old = visit("Old complaint", "Treated and discharged");
        jdbc.update("UPDATE encounters SET visit_datetime = ? WHERE id = ?", java.sql.Timestamp.valueOf(LocalDate.now().minusYears(1).atTime(10, 0)), old);
        em.clear();
        assertThat(report()).doesNotContain("Old complaint").contains("1 visit is not in this report");
        jdbc.update("UPDATE patients SET arrival_date = NULL WHERE id = ?", patient);
        em.clear();
        assertThat(report()).contains("Old complaint", "Not recorded");
    }

    @Test
    void onlyTheDoctorOpensIt() throws Exception {
        for (String who : new String[] {tokens.nurse(), tokens.hotel(), tokens.employee("Rita Test", "rita-login", (long) patient)}) {
            mvc.perform(get("/api/patients/" + patient + "/medical-report/html").header("Authorization", who)).andExpect(status().isForbidden());
        }
    }

    @Test
    void aRecordAddedByMistakeIsHiddenAndComesBackButNeverOneWithAVisit() throws Exception {
        String hide = "/api/patients/" + patient + "/hide";
        mvc.perform(post(hide).header("Authorization", tokens.nurse()).contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\" \"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post(hide).header("Authorization", tokens.hotel()).contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"x\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post(hide).header("Authorization", tokens.nurse()).contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Typed twice\"}"))
                .andExpect(status().isOk());
        String listed = "$[?(@.id == " + patient + ")]";
        mvc.perform(get("/api/patients").header("Authorization", tokens.doctor())).andExpect(jsonPath(listed).isEmpty());
        mvc.perform(get("/api/patients?q=Rita").header("Authorization", tokens.doctor())).andExpect(jsonPath(listed).isEmpty());
        mvc.perform(get("/api/patients/hidden").header("Authorization", tokens.doctor()))
                .andExpect(jsonPath("$[0].id").value(patient)).andExpect(jsonPath("$[0].reason").value("Typed twice"));

        mvc.perform(post("/api/patients/" + patient + "/restore").header("Authorization", tokens.doctor())).andExpect(status().isOk());
        mvc.perform(get("/api/patients").header("Authorization", tokens.doctor())).andExpect(jsonPath(listed).isNotEmpty());
        visit("Cough", "Treated and discharged");
        mvc.perform(post(hide).header("Authorization", tokens.doctor()).contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Mistake\"}"))
                .andExpect(status().isConflict()).andExpect(status().reason(org.hamcrest.Matchers.containsString("a visit")));
    }
}
