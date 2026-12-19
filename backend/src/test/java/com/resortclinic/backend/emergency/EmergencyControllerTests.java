package com.resortclinic.backend.emergency;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;
import com.resortclinic.backend.support.TestTokens;
import com.resortclinic.backend.user.Role;
import com.resortclinic.backend.user.User;
import com.resortclinic.backend.user.UserRepository;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestTokens.class)
@Transactional
class EmergencyControllerTests {

    /** A tiny 1x1 PNG, like the photo a patient takes with the phone. */
    private static final String PHOTO = "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==";

    private static final String REPORT = """
            {"type":"Near drowning","location":"Main pool","description":"Child pulled from water","photo":"%s"}""".formatted(PHOTO);

    private static final String REPORT_WITHOUT_PHOTO = """
            {"type":"Near drowning","location":"Main pool","description":"Child pulled from water"}""";

    @Autowired private MockMvc mockMvc;
    @Autowired private TestTokens tokens;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private UserRepository users;

    private String patientToken;

    @BeforeEach
    void patientAccount() {
        users.save(User.patientAccount("Ivan Petrov", "test-ivan", "-", patientId()));
        patientToken = tokens.bearer("test-ivan", "Ivan Petrov", Role.PATIENT);
    }

    /**
     * This PR is merged before the patients table exists (Menna PR1, Flyway V4). Without it any id works;
     * with it, users.patient_id must point to a real patient (foreign key), so we use the demo patient Ivan Petrov.
     */
    private Long patientId() {
        try {
            return jdbc.queryForObject("SELECT id FROM patients WHERE full_name = 'Ivan Petrov'", Long.class);
        } catch (DataAccessException noPatientsTableYet) {
            return 9001L;
        }
    }

    private Integer report(String token) throws Exception {
        String body = mockMvc.perform(post("/api/emergencies").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON).content(REPORT))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    @Test
    void aNurseReportGoesStraightToTheDoctor() throws Exception {
        Integer id = report(tokens.nurse());
        mockMvc.perform(get("/api/emergencies/active").header("Authorization", tokens.doctor()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == " + id + ")].status").value("SENT"))
                .andExpect(jsonPath("$[?(@.id == " + id + ")].reporterRole").value("NURSE"));
    }

    @Test
    void aPatientReportWaitsForTheNurseAndTheDoctorDoesNotSeeItYet() throws Exception {
        Integer id = report(patientToken);
        mockMvc.perform(get("/api/emergencies/pending-review").header("Authorization", tokens.nurse()))
                .andExpect(jsonPath("$[?(@.id == " + id + ")].status").value("PENDING_REVIEW"));
        mockMvc.perform(get("/api/emergencies/active").header("Authorization", tokens.doctor()))
                .andExpect(jsonPath("$[?(@.id == " + id + ")]").isEmpty());
        // the doctor cannot act on it before the nurse sent it
        mockMvc.perform(patch("/api/emergencies/" + id + "/advance").header("Authorization", tokens.doctor()))
                .andExpect(status().isConflict());
    }

    @Test
    void theNurseApprovesAndTheDoctorReceivesIt() throws Exception {
        Integer id = report(patientToken);
        mockMvc.perform(patch("/api/emergencies/" + id + "/approve").header("Authorization", tokens.nurse()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SENT"));
        mockMvc.perform(get("/api/emergencies/active").header("Authorization", tokens.doctor()))
                .andExpect(jsonPath("$[?(@.id == " + id + ")].reportedByPatient").value(true));
    }

    @Test
    void theNurseDeclinesWithAdviceAndThePatientSeesIt() throws Exception {
        Integer id = report(patientToken);
        mockMvc.perform(patch("/api/emergencies/" + id + "/decline").header("Authorization", tokens.nurse())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"advice\":\"\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(patch("/api/emergencies/" + id + "/decline").header("Authorization", tokens.nurse())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"advice\":\"Drink water, rest in the shade and come to the clinic at 10:00.\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DECLINED"));

        mockMvc.perform(get("/api/emergencies/mine").header("Authorization", patientToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].status").value("DECLINED"))
                .andExpect(jsonPath("$[0].nurseAdvice").value("Drink water, rest in the shade and come to the clinic at 10:00."));
        // a reviewed report cannot be reviewed again
        mockMvc.perform(patch("/api/emergencies/" + id + "/approve").header("Authorization", tokens.nurse()))
                .andExpect(status().isConflict());
    }

    @Test
    void onlyTheNurseReviews() throws Exception {
        Integer id = report(patientToken);
        mockMvc.perform(patch("/api/emergencies/" + id + "/approve").header("Authorization", tokens.doctor()))
                .andExpect(status().isForbidden());
    }

    @Test
    void aGuestReportFromTheLoginPageAlsoGoesToTheNurse() throws Exception {
        mockMvc.perform(post("/api/emergencies/public").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"type":"Allergic reaction","location":"Beach bar","phone":"+49 1511234567","photo":"%s"}""".formatted(PHOTO)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.photo").value(PHOTO))
                .andExpect(jsonPath("$.reporterRole").value("GUEST"))
                .andExpect(jsonPath("$.reportedBy").value("Guest"))
                .andExpect(jsonPath("$.status").value("PENDING_REVIEW"));
    }

    @Test
    void patientsAndGuestsMustAddAPhotoButTheNurseDoesNot() throws Exception {
        mockMvc.perform(post("/api/emergencies").header("Authorization", patientToken)
                        .contentType(MediaType.APPLICATION_JSON).content(REPORT_WITHOUT_PHOTO))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/emergencies/public")
                        .contentType(MediaType.APPLICATION_JSON).content(REPORT_WITHOUT_PHOTO))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/emergencies").header("Authorization", tokens.nurse())
                        .contentType(MediaType.APPLICATION_JSON).content(REPORT_WITHOUT_PHOTO))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.reportedBy").value("Nurse Mona Ali"));
    }

    @Test
    void thePhotoMustBeAnImage() throws Exception {
        mockMvc.perform(post("/api/emergencies/public").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"Fall\",\"location\":\"Pool\",\"photo\":\"data:text/html;base64,PGgxPg==\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void locationAndTypeAreMandatory() throws Exception {
        mockMvc.perform(post("/api/emergencies/public").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"Fall\",\"location\":\"\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void theDoctorReceivesButDoesNotSendReports() throws Exception {
        mockMvc.perform(post("/api/emergencies").header("Authorization", tokens.doctor())
                        .contentType(MediaType.APPLICATION_JSON).content(REPORT))
                .andExpect(status().isForbidden());
    }

    @Test
    void doctorMovesTheAlertThroughAllStatuses() throws Exception {
        Integer id = report(tokens.nurse());
        for (String next : new String[] {"ACKNOWLEDGED", "ON_THE_WAY", "COMPLETED"}) {
            mockMvc.perform(patch("/api/emergencies/" + id + "/advance").header("Authorization", tokens.doctor()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value(next));
        }
        mockMvc.perform(patch("/api/emergencies/" + id + "/advance").header("Authorization", tokens.doctor()))
                .andExpect(status().isConflict());
    }

    @Test
    void onlyTheDoctorCanChangeTheStatus() throws Exception {
        Integer id = report(tokens.nurse());
        mockMvc.perform(patch("/api/emergencies/" + id + "/advance").header("Authorization", tokens.nurse()))
                .andExpect(status().isForbidden());
    }

    @Test
    void reportsCannotBeDeleted() throws Exception {
        Integer id = report(tokens.nurse());
        mockMvc.perform(delete("/api/emergencies/" + id).header("Authorization", tokens.doctor()))
                .andExpect(status().is4xxClientError());
    }
}
