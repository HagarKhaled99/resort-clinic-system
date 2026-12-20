package com.resortclinic.backend.encounter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.hamcrest.Matchers;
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

import com.resortclinic.backend.dss.DssKnowledgeBase;
import com.resortclinic.backend.medication.MedicationService;
import com.resortclinic.backend.support.TestTokens;

/**
 * Automatic decision-support check when the visit is saved: warnings must be acknowledged, a critical one needs a reason,
 * the override is recorded (rule, reason, doctor, visit, time), and nothing is saved or taken from stock before that.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestTokens.class)
@Transactional
class DssSubmitTests {

    @Autowired private MockMvc mockMvc;
    @Autowired private TestTokens tokens;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private MedicationService medications;
    @Autowired private DssKnowledgeBase knowledgeBase;

    private Long patient;
    private Long paracetamol;

    @BeforeEach
    void setUp() {
        patient = jdbc.queryForObject("SELECT id FROM patients WHERE full_name = 'Ivan Petrov'", Long.class);
        jdbc.update("UPDATE patients SET sex = 'MALE', allergy_status = 'NO_KNOWN_ALLERGIES', allergies = NULL, "
                + "chronic_diseases = NULL WHERE id = ?", patient);
        paracetamol = jdbc.queryForObject("SELECT id FROM medications WHERE name = 'Paracetamol 500mg'", Long.class);
        for (String code : List.of("CDS-01", "CDS-02", "CDS-03", "CDS-04")) {
            knowledgeBase.approve(code, knowledgeBase.rule(code).version(), null, "test review");
        }
    }

    /** NEWS2 12 (rr 25, SpO2 91, BP 95, pulse 120, 39.5 °C, alert, on air): CDS-04 critical + CDS-02 high. */
    private String visit(String acknowledgements) {
        return """
                {"patientId":%d,"complaint":"Fever, Cough","classification":"Respiratory","diagnosis":"Pneumonia",
                 "diagnosisStatus":"PROVISIONAL",
                 "vitalSigns":{"respiratoryRate":25,"spo2":91,"systolic":95,"pulse":120,"temperature":39.5,
                               "consciousness":"A","onOxygen":false},
                 "prescriptions":[{"medicationId":%d,"quantity":4}],"submissionId":"form-1"%s}
                """.formatted(patient, paracetamol, acknowledgements);
    }

    private long encounters() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM encounters WHERE patient_id = ?", Long.class, patient);
    }

    @Test
    void warningsMustBeAcknowledgedAndACriticalOneNeedsAReason() throws Exception {
        int stock = medications.get(paracetamol).totalQuantity();
        long before = encounters();

        mockMvc.perform(post("/api/encounters").header("Authorization", tokens.doctor())
                        .contentType(MediaType.APPLICATION_JSON).content(visit("")))
                .andExpect(status().isConflict())
                .andExpect(status().reason(Matchers.containsString("CDS-04")));

        mockMvc.perform(post("/api/encounters").header("Authorization", tokens.doctor())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(visit(", \"acknowledgedAlerts\":[{\"ruleCode\":\"CDS-02\"},{\"ruleCode\":\"CDS-04\"}]")))
                .andExpect(status().isConflict())
                .andExpect(status().reason(Matchers.containsString("reason required")));

        // nothing saved, nothing taken from stock
        assertThat(encounters()).isEqualTo(before);
        assertThat(medications.get(paracetamol).totalQuantity()).isEqualTo(stock);

        String acknowledged = ", \"acknowledgedAlerts\":[{\"ruleCode\":\"CDS-02\"},"
                + "{\"ruleCode\":\"CDS-04\",\"subject\":\"NEWS2 aggregate\",\"reason\":\"Ambulance already called\"}]";
        String saved = mockMvc.perform(post("/api/encounters").header("Authorization", tokens.doctor())
                        .contentType(MediaType.APPLICATION_JSON).content(visit(acknowledged)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        Long encounterId = Long.valueOf(saved.replaceAll("(?s)^\\{\"id\":(\\d+).*", "$1"));
        Long doctorId = jdbc.queryForObject("SELECT id FROM users WHERE username = 'doctor'", Long.class);

        var override = jdbc.queryForMap("SELECT * FROM dss_alert_log WHERE encounter_id = ? AND rule_code = 'CDS-04'", encounterId);
        assertThat(override.get("acknowledged")).isEqualTo(true);
        assertThat(override.get("override_reason")).isEqualTo("Ambulance already called");
        assertThat(override.get("user_id")).isEqualTo(doctorId);
        assertThat(override.get("shown_at")).isNotNull();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dss_alert_log WHERE encounter_id = ? AND rule_code = 'CDS-02'",
                Long.class, encounterId)).isEqualTo(2L); // respiration rate and SpO2
        assertThat(medications.get(paracetamol).totalQuantity()).isEqualTo(stock - 4);

        // the same visit sent again (double click): refused, no second visit, no second stock deduction
        mockMvc.perform(post("/api/encounters").header("Authorization", tokens.doctor())
                        .contentType(MediaType.APPLICATION_JSON).content(visit(acknowledged)))
                .andExpect(status().isConflict())
                .andExpect(status().reason(Matchers.containsString("already saved")));
        assertThat(encounters()).isEqualTo(before + 1);
        assertThat(medications.get(paracetamol).totalQuantity()).isEqualTo(stock - 4);
    }

    @Test
    void aVisitWithoutWarningsIsSavedWithoutAcknowledgement() throws Exception {
        mockMvc.perform(post("/api/encounters").header("Authorization", tokens.doctor())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"patientId":%d,"complaint":"Sunburn","classification":"Skin & Allergy","diagnosis":"Sunburn",
                                 "vitalSigns":{"respiratoryRate":16,"spo2":97,"systolic":125,"pulse":72,"temperature":36.8,
                                               "consciousness":"A","onOxygen":false}}
                                """.formatted(patient)))
                .andExpect(status().isCreated());
    }

    @Test
    void unapprovedRulesNeverBlockSaving() throws Exception {
        knowledgeBase.reject("CDS-04", knowledgeBase.rule("CDS-04").version(), null, "test");
        jdbc.update("UPDATE dss_rules SET approval_status = 'PENDING', approved_version = NULL WHERE code IN ('CDS-02', 'CDS-03')");
        mockMvc.perform(post("/api/encounters").header("Authorization", tokens.doctor())
                        .contentType(MediaType.APPLICATION_JSON).content(visit("")))
                .andExpect(status().isCreated());
    }
}
