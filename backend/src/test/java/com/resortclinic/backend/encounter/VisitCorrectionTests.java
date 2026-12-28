package com.resortclinic.backend.encounter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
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

/** Several complaints, diagnoses and treatments; prescriptions inside and outside the stock; correcting a saved visit. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestTokens.class)
@Transactional
class VisitCorrectionTests {

    @Autowired private MockMvc mvc;
    @Autowired private TestTokens tokens;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private jakarta.persistence.EntityManager em;

    private Long patient;
    private Long paracetamol;

    @BeforeEach
    void setUp() {
        patient = jdbc.queryForObject("SELECT id FROM patients WHERE full_name = 'Ivan Petrov'", Long.class);
        jdbc.update("UPDATE patients SET sex = 'MALE', allergy_status = 'NO_KNOWN_ALLERGIES', allergies = NULL WHERE id = ?", patient);
        paracetamol = jdbc.queryForObject("SELECT id FROM medications WHERE name = 'Paracetamol 500mg'", Long.class);
    }

    private int stock() {
        em.flush();
        return jdbc.queryForObject("SELECT SUM(quantity) FROM medication_batches WHERE medication_id = ?", Integer.class, paracetamol);
    }

    private String visit(String prescriptions, String extra) {
        return """
                {"patientId":%d,"mainComplaints":["Fever","Cough","fever "],"classification":"Respiratory",
                 "diagnoses":["Acute bronchitis"],"suspectedDiagnoses":["Pneumonia","Asthma exacerbation"],
                 "treatments":["Nebulization","Oxygen"],"furtherInstructions":["Rest","Stay hydrated"],
                 "investigations":[{"label":"Chest X-ray","category":"XRAY"},{"label":"CBC","category":"LAB_BLOOD"}],
                 "prescriptions":[%s]%s}""".formatted(patient, prescriptions, extra);
    }

    private String save(String prescriptions) throws Exception {
        return mvc.perform(post("/api/encounters").header("Authorization", tokens.doctor()).contentType(MediaType.APPLICATION_JSON)
                .content(visit(prescriptions, ""))).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
    }

    private ResultActions correct(String saved, String prescriptions, int revision) throws Exception {
        return mvc.perform(put("/api/encounters/" + JsonPath.read(saved, "$.id")).header("Authorization", tokens.doctor())
                .contentType(MediaType.APPLICATION_JSON).content(visit(prescriptions, ",\"revision\":" + revision)));
    }

    private static int revision(String saved) {
        return JsonPath.read(saved, "$.revision");
    }

    @Test
    void theListsAreSavedAndReadAndSuspectedStaysApartFromConfirmed() throws Exception {
        String saved = save("");
        mvc.perform(get("/api/encounters/" + JsonPath.read(saved, "$.id")).header("Authorization", tokens.doctor()))
                .andExpect(jsonPath("$.mainComplaints.length()").value(2))
                .andExpect(jsonPath("$.diagnoses[0]").value("Acute bronchitis"))
                .andExpect(jsonPath("$.suspectedDiagnoses.length()").value(2))
                .andExpect(jsonPath("$.diagnosis").value("Acute bronchitis"))
                .andExpect(jsonPath("$.diagnosisStatus").value("CONFIRMED"))
                .andExpect(jsonPath("$.treatments[1]").value("Oxygen"))
                .andExpect(jsonPath("$.furtherInstructions[0]").value("Rest"))
                .andExpect(jsonPath("$.investigations[0].category").value("XRAY"));
    }

    @Test
    void onlyWhatTheClinicDispensesLeavesTheStockAndCorrectionsMoveTheDifference() throws Exception {
        int start = stock();
        String line = "{\"medicationId\":%d,\"quantity\":10}".formatted(paracetamol);
        String external = "{\"name\":\"Augmentin 625 mg\",\"dose\":\"1 tablet\",\"frequency\":\"2x daily\",\"durationDays\":5,\"route\":\"Oral\"}";
        String saved = save(line + "," + external);
        assertThat(stock()).isEqualTo(start - 10);
        assertThat(JsonPath.<String>read(saved, "$.prescriptions[1].source")).isEqualTo("MANUAL");
        assertThat(JsonPath.<Boolean>read(saved, "$.prescriptions[1].dispensed")).isFalse();
        int id = JsonPath.read(saved, "$.prescriptions[0].id");

        // saved again without a change: nothing moves
        String same = "{\"id\":%d,\"medicationId\":%d,\"quantity\":%s,\"dispensed\":%s}";
        String second = correct(saved, same.formatted(id, paracetamol, 10, true), revision(saved)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(stock()).isEqualTo(start - 10);
        assertThat(JsonPath.<Integer>read(second, "$.prescriptions.length()")).isEqualTo(1);

        String third = correct(second, same.formatted(id, paracetamol, 4, true), revision(second)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(stock()).isEqualTo(start - 4);
        String fourth = correct(third, same.formatted(id, paracetamol, 4, false), revision(third)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(stock()).isEqualTo(start);   // bought in a pharmacy instead
        String fifth = correct(fourth, same.formatted(id, paracetamol, 6, true), revision(fourth)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(stock()).isEqualTo(start - 6);
        correct(fifth, "", revision(fifth)).andExpect(status().isOk()).andExpect(jsonPath("$.prescriptions").isEmpty());
        assertThat(stock()).isEqualTo(start);

        int encounter = JsonPath.read(saved, "$.id");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM encounter_history WHERE encounter_id = ?", Integer.class, encounter)).isEqualTo(5);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM prescriptions WHERE encounter_id = ? AND removed_at IS NOT NULL", Integer.class, encounter)).isEqualTo(2);
    }

    @Test
    void anOldFormCannotOverwriteANewerVersionAndANurseCannotCorrect() throws Exception {
        String saved = save("");
        correct(saved, "", revision(saved)).andExpect(status().isOk());
        correct(saved, "", revision(saved)).andExpect(status().isConflict());
        mvc.perform(put("/api/encounters/" + JsonPath.read(saved, "$.id")).header("Authorization", tokens.nurse())
                .contentType(MediaType.APPLICATION_JSON).content(visit("", ",\"revision\":1"))).andExpect(status().isForbidden());
    }

    @Test
    void aMedicineOutsideTheStockCannotBeDispensedAndNeedsAName() throws Exception {
        for (String line : new String[] {"{\"name\":\"Augmentin\",\"dispensed\":true,\"quantity\":3}", "{\"dose\":\"1\"}",
                "{\"medicationId\":" + paracetamol + "}"}) {
            mvc.perform(post("/api/encounters").header("Authorization", tokens.doctor()).contentType(MediaType.APPLICATION_JSON)
                    .content(visit(line, ""))).andExpect(status().isBadRequest());
        }
    }

    @Test
    void anOverrideOfAManuallyTypedPenicillinIsRecordedAndNotAskedAgainOnCorrection() throws Exception {
        jdbc.update("UPDATE patients SET allergy_status = 'DOCUMENTED', allergies = 'Penicillin' WHERE id = ?", patient);
        String line = "{\"name\":\"Augmentin\"}";
        mvc.perform(post("/api/encounters").header("Authorization", tokens.doctor()).contentType(MediaType.APPLICATION_JSON)
                .content(visit(line, ",\"acknowledgedAlerts\":[{\"ruleCode\":\"ALLERGY\",\"reason\":\"for all\"}]"))).andExpect(status().isConflict());
        String saved = mvc.perform(post("/api/encounters").header("Authorization", tokens.doctor()).contentType(MediaType.APPLICATION_JSON)
                .content(visit(line, ",\"acknowledgedAlerts\":[{\"ruleCode\":\"ALLERGY\",\"subject\":\"Augmentin\",\"reason\":\"Mild rash as a child, tolerated since\"}]")))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        int id = JsonPath.read(saved, "$.id");
        assertThat(jdbc.queryForObject("SELECT override_reason FROM dss_alert_log WHERE encounter_id = ? AND rule_code = 'ALLERGY'", String.class, id))
                .isEqualTo("Mild rash as a child, tolerated since");
        correct(saved, line, revision(saved)).andExpect(status().isOk());
        correct(saved, line, revision(saved)).andExpect(status().isConflict());
        String now = mvc.perform(get("/api/encounters/" + id).header("Authorization", tokens.doctor())).andReturn().getResponse().getContentAsString();
        correct(now, "{\"name\":\"Dicloxacillin\"}", revision(now)).andExpect(status().isConflict());   // another medicine is a new decision
    }

    @Test
    void theDoctorsOtherValuesAreReusableOncePerFieldAndNeverAboutAPatient() throws Exception {
        for (String label : new String[] {"Ear  ache", "ear ache"}) {
            option("{\"category\":\"MAIN_COMPLAINT\",\"label\":\"" + label + "\"}").andExpect(status().isOk()).andExpect(jsonPath("$.label").value("Ear ache"));
        }
        mvc.perform(get("/api/clinical-options").header("Authorization", tokens.doctor())).andExpect(jsonPath("$.MAIN_COMPLAINT.length()").value(1));
        for (String label : new String[] {"Ivan Petrov headache", "Call +20 100 123 4567", "Seen in room 12", "x"}) {
            option("{\"category\":\"DIAGNOSIS\",\"label\":\"" + label + "\"}").andExpect(status().isBadRequest());
        }
        option("{\"category\":\"RULES\",\"label\":\"Something\"}").andExpect(status().isBadRequest());
        mvc.perform(get("/api/clinical-options").header("Authorization", tokens.hotel())).andExpect(status().isForbidden());
    }

    private ResultActions option(String body) throws Exception {
        return mvc.perform(post("/api/clinical-options").header("Authorization", tokens.doctor()).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void anAddedOptionCanBeTakenOffTheListByTheDoctorOnly() throws Exception {
        jdbc.update("INSERT INTO clinical_options (category, label, label_key) VALUES ('CHEST', 'Test Rhonchi', 'test rhonchi')");
        for (String other : new String[] {tokens.nurse(), tokens.hotel()}) {
            mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/clinical-options")
                    .param("category", "CHEST").param("label", "Test Rhonchi").header("Authorization", other)).andExpect(status().isForbidden());
        }
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/clinical-options")
                .param("category", "CHEST").param("label", "test  RHONCHI").header("Authorization", tokens.doctor())).andExpect(status().isNoContent());
        org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM clinical_options WHERE label_key = 'test rhonchi'", Long.class)).isZero();
    }
}
