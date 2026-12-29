package com.resortclinic.backend.prescription;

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
import com.resortclinic.backend.support.Portal;
import com.resortclinic.backend.support.TestTokens;

/** Issuing, sending and reading a prescription: nothing internal gets out, nobody else can read it, nothing is sent twice. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestTokens.class)
@Transactional
class IssuedPrescriptionTests {

    @Autowired private MockMvc mvc;
    @Autowired private TestTokens tokens;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PrescriptionDocument document;
    @Autowired private jakarta.persistence.EntityManager em;

    private String login;
    private Portal.Person nora;
    private Portal.Person erik;
    private String visit;
    private int encounter;

    @BeforeEach
    void aRegisteredPatientWithASavedVisit() throws Exception {
        Portal portal = new Portal(mvc, tokens);
        login = portal.checkIn("SR-121", """
                {"fullName":"Nora Lind","passportNumber":"SE7712001","dateOfBirth":"1977-12-01","sex":"FEMALE","nationality":"Swedish","phone":"+46 701234567"}""", """
                {"fullName":"Erik Lind","passportNumber":"SE7503112","dateOfBirth":"1975-03-11","sex":"MALE","nationality":"Swedish"}""");
        nora = portal.register(login, "Nora Lind", "1977-12-01", "SE7712001", "1234", null);
        erik = portal.register(login, "Erik Lind", "1975-03-11", "SE7503112", "5678", null);
        jdbc.update("UPDATE patients SET allergy_status = 'NO_KNOWN_ALLERGIES', allergies = NULL WHERE id = ?", nora.patientId());
        em.clear();
        visit = save(post("/api/encounters"), "Azithromycin 500 mg", "").andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        encounter = JsonPath.read(visit, "$.id");
    }

    private ResultActions save(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request, String medicine, String extra) throws Exception {
        return mvc.perform(request.header("Authorization", tokens.doctor()).contentType(MediaType.APPLICATION_JSON).content("""
                {"patientId":%d,"mainComplaints":["Cough"],"classification":"Respiratory","diagnoses":["Acute bronchitis"],
                 "suspectedDiagnoses":["SECRET-SUSPICION"],"notes":"SECRET-NOTE","examination":"SECRET-EXAM",
                 "furtherInstructions":["Drink <enough> & rest"],"investigations":[{"label":"Chest X-ray","category":"XRAY"}],
                 "prescriptions":[{"name":"%s","dose":"1 tablet","frequency":"once daily","durationDays":3,"route":"Oral","quantity":3}]%s}"""
                .formatted(nora.patientId(), medicine, extra)));
    }

    private ResultActions issue(boolean confirmed, String reason) throws Exception {
        String preview = mvc.perform(get("/api/encounters/" + encounter + "/prescription").header("Authorization", tokens.doctor()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        return mvc.perform(post("/api/encounters/" + encounter + "/prescription").header("Authorization", tokens.doctor())
                .contentType(MediaType.APPLICATION_JSON).content("{\"visitRevision\":%d,\"confirmed\":%s,\"reason\":%s}"
                        .formatted(JsonPath.<Integer>read(preview, "$.visitRevision"), confirmed, reason == null ? "null" : "\"" + reason + "\"")));
    }

    private int issued() throws Exception {
        return JsonPath.read(issue(true, null).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.id");
    }

    private ResultActions send(int id) throws Exception {
        return mvc.perform(post("/api/issued-prescriptions/" + id + "/send").header("Authorization", tokens.doctor()));
    }

    private ResultActions portal(Portal.Person person, String path) throws Exception {
        var request = get("/api/patients/me/prescriptions" + path).header("Authorization", login).header("X-Patient-Id", String.valueOf(person.patientId()));
        if (person.identity() != null) request.header("X-Identity-Token", person.identity());
        return mvc.perform(request);
    }

    @Test
    void theIncompleteCheckMustBeConfirmedAndIssuingTwiceGivesOneDocument() throws Exception {
        mvc.perform(get("/api/encounters/" + encounter + "/prescription").header("Authorization", tokens.doctor()))
                .andExpect(jsonPath("$.incomplete[0]").value(org.hamcrest.Matchers.containsString("Medication safety check incomplete – doctor review required.")));
        issue(false, null).andExpect(status().isConflict());
        int first = issued();
        assertThat(issued()).isEqualTo(first);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM issued_prescriptions WHERE encounter_id = ?", Integer.class, encounter)).isEqualTo(1);
    }

    @Test
    void onlyTheTestsTheDoctorRequestedAreSavedAndPrintedInTheReport() throws Exception {
        String body = mvc.perform(post("/api/encounters").header("Authorization", tokens.doctor()).contentType(MediaType.APPLICATION_JSON).content("""
                {"patientId":%d,"mainComplaints":["Flank pain"],"classification":"Other","diagnoses":["Pyelonephritis"],
                 "investigations":[{"label":"Urinalysis","category":"LAB_URINE"},{"label":"urinalysis ","category":"LAB_URINE"},{"label":"Urine culture, midstream","category":"LAB_URINE"}],
                 "suggestionDecisions":[
                   {"ruleCode":"SUG-28","ruleVersion":2,"kind":"INVESTIGATION","suggestion":"Urinalysis","decision":"ACCEPTED","finalLabel":"Urinalysis"},
                   {"ruleCode":"SUG-28","ruleVersion":2,"kind":"INVESTIGATION","suggestion":"Urine culture","decision":"EDITED","finalLabel":"Urine culture, midstream"},
                   {"ruleCode":"SUG-42","ruleVersion":2,"kind":"INVESTIGATION","suggestion":"Ketones (urine or blood)","decision":"REJECTED"}]}"""
                .formatted(nora.patientId()))).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        encounter = JsonPath.read(body, "$.id");
        em.flush();
        em.clear();
        mvc.perform(get("/api/encounters/" + encounter).header("Authorization", tokens.doctor())).andExpect(status().isOk())
                .andExpect(jsonPath("$.investigations[*].label").value(org.hamcrest.Matchers.contains("Urinalysis", "Urine culture, midstream")));
        assertThat(jdbc.queryForList("SELECT decision FROM dss_suggestion_decisions WHERE encounter_id = ? ORDER BY id", String.class, encounter))
                .containsExactly("ACCEPTED", "EDITED", "REJECTED");
        // no medicine: nothing to print on a prescription; the requests are in the medical report
        issue(true, null).andExpect(status().isBadRequest()).andExpect(status().reason("The visit has no medicine to print."));
        assertThat(mvc.perform(get("/api/patients/" + nora.patientId() + "/medical-report/html").header("Authorization", tokens.doctor()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8))
                .containsOnlyOnce("Urinalysis").contains("Urine culture, midstream").doesNotContain("Ketones", "SUG-");
    }

    @Test
    void savingAndIssuingPublishNothingSendingDoesOnceAndTheTextHasNothingInternal() throws Exception {
        portal(nora, "").andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        int id = issued();
        portal(nora, "").andExpect(jsonPath("$").isEmpty());
        portal(nora, "/" + id + "/html").andExpect(status().isNotFound());

        send(id).andExpect(status().isOk()).andExpect(jsonPath("$.timesSent").value(1));
        send(id).andExpect(jsonPath("$.timesSent").value(2));
        portal(nora, "").andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].isNew").value(true));
        String html = portal(nora, "/" + id + "/html").andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(html).contains("Nora Lind", "Acute bronchitis", "Azithromycin 500 mg", "Doctor's signature")
                .doesNotContain("Chest X-ray", "Drink", "SECRET", "incomplete", "NEWS2", "ALLERGY", "Suspected");
        portal(nora, "").andExpect(jsonPath("$[0].isNew").value(false));
        byte[] pdf = portal(nora, "/" + id + "/pdf").andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        assertThat(new String(pdf, 0, 5, java.nio.charset.StandardCharsets.ISO_8859_1)).isEqualTo("%PDF-");
    }

    @Test
    void anotherGuestOfTheRoomTheHotelAndTheNurseCannotReadIt() throws Exception {
        int id = issued();
        send(id);
        portal(erik, "").andExpect(jsonPath("$").isEmpty());
        portal(erik, "/" + id + "/pdf").andExpect(status().isNotFound());
        portal(new Portal.Person(nora.patientId(), null), "").andExpect(status().isForbidden());
        portal(new Portal.Person(nora.patientId(), erik.identity()), "/" + id + "/html").andExpect(status().isForbidden());
        for (String who : new String[] {tokens.hotel(), tokens.nurse(), login}) {
            mvc.perform(get("/api/issued-prescriptions/" + id + "/html").header("Authorization", who)).andExpect(status().isForbidden());
            mvc.perform(get("/api/encounters/" + encounter + "/prescription").header("Authorization", who)).andExpect(status().isForbidden());
        }
    }

    @Test
    void aCorrectionIsANewRevisionWithAReasonAndTheOldOneStays() throws Exception {
        int first = issued();
        send(first);
        String now = mvc.perform(get("/api/encounters/" + encounter).header("Authorization", tokens.doctor())).andReturn().getResponse().getContentAsString();
        save(put("/api/encounters/" + encounter), "Doxycycline 100 mg", ",\"revision\":" + JsonPath.<Integer>read(now, "$.revision")).andExpect(status().isOk());

        issue(true, null).andExpect(status().isBadRequest());
        String second = issue(true, "Other antibiotic").andExpect(status().isOk()).andExpect(jsonPath("$.revision").value(2)).andReturn().getResponse().getContentAsString();
        send(first).andExpect(status().isConflict());
        portal(nora, "").andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].replaced").value(true));
        send(JsonPath.read(second, "$.id"));
        portal(nora, "").andExpect(jsonPath("$.length()").value(2)).andExpect(jsonPath("$[0].replaced").value(false));
        mvc.perform(get("/api/issued-prescriptions/" + first + "/html").header("Authorization", tokens.doctor()))
                .andExpect(result -> assertThat(result.getResponse().getContentAsString()).contains("Azithromycin", "Replaced by a newer version"));
    }

    @Test
    void anAllergyRecordedAfterTheVisitBlocksIssuingUntilTheDoctorDecides() throws Exception {
        jdbc.update("UPDATE patients SET allergy_status = 'DOCUMENTED', allergies = 'macrolides' WHERE id = ?", nora.patientId());
        em.clear();
        issue(true, null).andExpect(status().isConflict()).andExpect(status().reason(org.hamcrest.Matchers.containsString("ALLERGY")));
    }

    @Test
    void aLongPrescriptionContinuesOnMorePagesWithoutLosingAnything() throws Exception {
        var medicines = java.util.stream.IntStream.rangeClosed(1, 25).mapToObj(i -> new PrescriptionContent.Medicine("Medicine-" + i, "ingredient", "5 mg",
                "1 tablet", "daily", "5 days", "Oral", 5, "Take after food. ".repeat(6), false)).toList();
        var content = new PrescriptionContent("Clinic", null, null, "Dr. Test", null, null, "Łukasz Müller Ελένη", java.time.LocalDate.now(),
                java.util.List.of("Diagnosis"), medicines, java.util.List.of(), java.util.List.of(), java.util.List.of("LAST-INSTRUCTION"), null);
        byte[] pdf = document.pdf(content, new PrescriptionDocument.Head("RX-1", 1, "today", "FINAL"));
        try (var doc = org.apache.pdfbox.Loader.loadPDF(pdf)) {
            String text = new org.apache.pdfbox.text.PDFTextStripper().getText(doc);
            assertThat(doc.getNumberOfPages()).isGreaterThan(1);
            assertThat(doc.getPage(0).getMediaBox().getHeight()).isBetween(841f, 843f);
            for (int i = 1; i <= 25; i++) assertThat(text).contains("Medicine-" + i);
            assertThat(text).contains("LAST-INSTRUCTION", "Doctor's signature", "Łukasz Müller Ελένη", "Page 2 of");
        }
        java.nio.file.Files.write(java.nio.file.Path.of("target/sample-prescription.pdf"), pdf);
    }
}
