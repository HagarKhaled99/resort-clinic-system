package com.resortclinic.backend.encounter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;
import com.resortclinic.backend.support.TestTokens;

/**
 * Instructor feedback: the nurse may record objective vital signs before the visit (optional); interpreting them,
 * decision support, diagnosis, treatment, warning overrides, rule approval and emergency handling stay with the doctor.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestTokens.class)
@Transactional
class NurseVitalSignsTests {

    private static final String VITALS = """
            {"systolic":118,"diastolic":76,"pulse":84,"temperature":37.6,"respiratoryRate":18,"spo2":97,
             "onOxygen":false,"consciousness":"a","weight":72.5}""";

    @Autowired private MockMvc mockMvc;
    @Autowired private TestTokens tokens;
    @Autowired private JdbcTemplate jdbc;

    private Long patient;
    private Long other;

    @BeforeEach
    void setUp() {
        patient = jdbc.queryForObject("SELECT id FROM patients WHERE full_name = 'Ivan Petrov'", Long.class);
        other = jdbc.queryForObject("SELECT MIN(id) FROM patients WHERE id <> ?", Long.class, patient);
    }

    private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder r, String token, String body) {
        return r.header("Authorization", token).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private Long recordAsNurse(Long patientId) throws Exception {
        String body = mockMvc.perform(json(post("/api/patients/" + patientId + "/vital-signs"), tokens.nurse(), VITALS))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    private String visit(Long nurseVitalsId, String submissionId) {
        return """
                {"patientId":%d,"complaint":"Sore throat","classification":"Respiratory",
                 "diagnosis":"Pharyngitis / tonsillitis","diagnosisStatus":"PROVISIONAL",
                 "vitalSigns":{"systolic":118,"diastolic":76,"pulse":84,"temperature":37.6,"respiratoryRate":18,"spo2":97,
                               "onOxygen":false,"consciousness":"A"},
                 "submissionId":"%s"%s}
                """.formatted(patient, submissionId, nurseVitalsId == null ? "" : ",\"nurseVitalSignsId\":" + nurseVitalsId);
    }

    @Test
    void theNurseRecordsObjectiveValuesOnlyAndNobodyElseUsesThisStep() throws Exception {
        String body = mockMvc.perform(json(post("/api/patients/" + patient + "/vital-signs"), tokens.nurse(), VITALS))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.pulse").value(84))
                .andExpect(jsonPath("$.consciousness").value("A"))
                .andExpect(jsonPath("$.recordedBy").isNotEmpty())
                .andReturn().getResponse().getContentAsString().toLowerCase();
        // no interpretation in the answer: no score, band, severity or advice
        assertThat(body).doesNotContain("news2", "score", "severity", "risk", "alert", "fever");

        mockMvc.perform(json(post("/api/patients/" + patient + "/vital-signs"), tokens.doctor(), VITALS))
                .andExpect(status().isForbidden());
        mockMvc.perform(json(post("/api/patients/" + patient + "/vital-signs"), tokens.hotel(), VITALS))
                .andExpect(status().isForbidden());
        mockMvc.perform(json(post("/api/patients/" + patient + "/vital-signs"), tokens.nurse(), "{}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(json(post("/api/patients/" + patient + "/vital-signs"), tokens.nurse(), "{\"spo2\":130}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(json(post("/api/patients/999999/vital-signs"), tokens.nurse(), VITALS))
                .andExpect(status().isNotFound());
    }

    @Test
    void theDoctorSeesTheRecordingAndSavingTheVisitConfirmsIt() throws Exception {
        Long id = recordAsNurse(patient);
        mockMvc.perform(get("/api/patients/" + patient + "/vital-signs/open").header("Authorization", tokens.doctor()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(id))
                .andExpect(jsonPath("$[0].temperature").value(37.6));

        // another patient's recording cannot be attached to this visit
        Long foreign = recordAsNurse(other);
        mockMvc.perform(json(post("/api/encounters"), tokens.doctor(), visit(foreign, "nv-0")))
                .andExpect(status().isBadRequest());

        mockMvc.perform(json(post("/api/encounters"), tokens.doctor(), visit(id, "nv-1"))).andExpect(status().isCreated());
        Map<String, Object> row = jdbc.queryForMap("SELECT encounter_id, confirmed_by, confirmed_at FROM nurse_vital_signs WHERE id = ?", id);
        assertThat(row.get("encounter_id")).isNotNull();
        assertThat(row.get("confirmed_by")).isNotNull();
        assertThat(row.get("confirmed_at")).isNotNull();

        // confirmed: no longer offered, and not used for a second visit
        mockMvc.perform(get("/api/patients/" + patient + "/vital-signs/open").header("Authorization", tokens.doctor()))
                .andExpect(jsonPath("$.length()").value(0));
        mockMvc.perform(json(post("/api/encounters"), tokens.doctor(), visit(id, "nv-2"))).andExpect(status().isConflict());

        // the doctor still starts a visit without any nurse measurement
        mockMvc.perform(json(post("/api/encounters"), tokens.doctor(), visit(null, "nv-3"))).andExpect(status().isCreated());
    }

    @Test
    void interpretationDecisionsAndEmergenciesStayWithTheDoctor() throws Exception {
        String nurse = tokens.nurse();
        String clinical = "{\"patientId\":" + patient + ",\"vitalSigns\":{\"pulse\":120}}";
        mockMvc.perform(json(post("/api/dss/clinical"), nurse, clinical)).andExpect(status().isForbidden());
        mockMvc.perform(json(post("/api/dss/medication"), nurse, "{\"patientId\":" + patient + ",\"medicationIds\":[1]}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/dss/surveillance").header("Authorization", nurse)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/dss/patients/" + patient + "/alerts").header("Authorization", nurse)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/dss/rules").header("Authorization", nurse)).andExpect(status().isForbidden());
        mockMvc.perform(json(post("/api/encounters"), nurse, visit(null, "nv-n"))).andExpect(status().isForbidden());

        Long encounter = ((Number) JsonPath.read(mockMvc.perform(json(post("/api/encounters"), tokens.doctor(), visit(null, "nv-d")))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id")).longValue();
        String vitals = "{\"systolic\":118,\"diastolic\":76,\"pulse\":90,\"temperature\":37.0,\"respiratoryRate\":16,\"spo2\":98}";
        mockMvc.perform(json(put("/api/encounters/" + encounter + "/vital-signs"), nurse, vitals))
                .andExpect(status().isForbidden());

        Long emergency = ((Number) JsonPath.read(mockMvc.perform(post("/api/emergencies/public").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"Chest pain\",\"location\":\"Pool bar\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id")).longValue();
        mockMvc.perform(patch("/api/emergencies/" + emergency + "/advance").header("Authorization", nurse))
                .andExpect(status().isForbidden());
        mockMvc.perform(json(patch("/api/emergencies/" + emergency + "/decline"), nurse, "{\"advice\":\"Rest\"}"))
                .andExpect(status().isForbidden());

        // the doctor keeps all of them
        mockMvc.perform(json(post("/api/dss/clinical"), tokens.doctor(), clinical)).andExpect(status().isOk());
        mockMvc.perform(json(put("/api/encounters/" + encounter + "/vital-signs"), tokens.doctor(), vitals)).andExpect(status().isOk());
        mockMvc.perform(get("/api/dss/rules").header("Authorization", tokens.doctor())).andExpect(status().isOk());
    }
}
