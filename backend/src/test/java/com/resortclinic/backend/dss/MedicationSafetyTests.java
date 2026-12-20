package com.resortclinic.backend.dss;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import com.resortclinic.backend.dss.DssDtos.MedicationLine;
import com.resortclinic.backend.dss.DssDtos.MedicationRequest;
import com.resortclinic.backend.dss.DssEvaluation.DssAlert;
import com.resortclinic.backend.encounter.Encounter.PregnancyStatus;

import jakarta.persistence.EntityManager;

/**
 * Medication safety (MED rules, label facts V24): confirmed vs possible allergy matches, the FDA NSAID limits at 20 and
 * 30 weeks, checks marked INCOMPLETE when information is missing, and nothing shown from rules that are not approved.
 */
@SpringBootTest
@Transactional
class MedicationSafetyTests {

    @Autowired private MedicationSafetyService safety;
    @Autowired private DssKnowledgeBase knowledgeBase;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EntityManager entityManager;

    private Long patient;
    private Long ibuprofen;
    private Long paracetamol;

    @BeforeEach
    void setUp() {
        patient = jdbc.queryForObject("SELECT id FROM patients WHERE full_name = 'Anna Müller'", Long.class);
        jdbc.update("UPDATE patients SET sex = 'FEMALE', date_of_birth = ?, allergy_status = 'NO_KNOWN_ALLERGIES', allergies = NULL, "
                + "chronic_diseases = NULL, current_medicines = NULL WHERE id = ?", LocalDate.now().minusYears(30), patient);
        ibuprofen = jdbc.queryForObject("SELECT id FROM medications WHERE name = 'Ibuprofen 400mg'", Long.class);
        paracetamol = jdbc.queryForObject("SELECT id FROM medications WHERE name = 'Paracetamol 500mg'", Long.class);
    }

    private void approve(String... codes) {
        for (String code : codes) knowledgeBase.approve(code, knowledgeBase.rule(code).version(), null, "test review");
    }

    private void allergies(String status, String text) {
        jdbc.update("UPDATE patients SET allergy_status = ?, allergies = ? WHERE id = ?", status, text, patient);
        entityManager.clear(); // the next check reads the patient again
    }

    private MedicationLine check(Long medication, PregnancyStatus pregnancy, Integer weeks) {
        return safety.evaluate(new MedicationRequest(patient, List.of(medication), pregnancy, weeks)).lines().get(0);
    }

    private static List<String> codes(MedicationLine line) {
        return line.alerts().stream().map(DssAlert::ruleCode).toList();
    }

    @Test
    void anAllergyNamingTheIngredientIsAConfirmedMatchAPartialMentionOnlyPossible() {
        approve("MED-01");
        allergies("DOCUMENTED", "ibuprofen");
        DssAlert exact = check(ibuprofen, PregnancyStatus.NOT_PREGNANT, null).alerts().stream()
                .filter(a -> a.ruleCode().equals("MED-01")).findFirst().orElseThrow();
        assertThat(exact.match()).isEqualTo("CONFIRMED");

        allergies("DOCUMENTED", "rash after ibuprofen tablets");
        DssAlert partial = check(ibuprofen, PregnancyStatus.NOT_PREGNANT, null).alerts().stream()
                .filter(a -> a.ruleCode().equals("MED-01")).findFirst().orElseThrow();
        assertThat(partial.match()).isEqualTo("POSSIBLE");

        allergies("DOCUMENTED", "penicillin");
        assertThat(codes(check(paracetamol, PregnancyStatus.NOT_PREGNANT, null))).doesNotContain("MED-01");
    }

    @Test
    void aSynonymTheGuestWroteIsFound() {
        approve("MED-01");
        allergies("DOCUMENTED", "paracetamol");
        assertThat(codes(check(paracetamol, PregnancyStatus.NOT_PREGNANT, null))).contains("MED-01"); // label: acetaminophen
    }

    @Test
    void nsaidsInPregnancyFollowTheFdaLimitsAt20And30Weeks() {
        approve("MED-04");
        assertThat(codes(check(ibuprofen, PregnancyStatus.PREGNANT, 19))).doesNotContain("MED-04");
        assertThat(severity(check(ibuprofen, PregnancyStatus.PREGNANT, 20))).isEqualTo("WARNING");
        assertThat(severity(check(ibuprofen, PregnancyStatus.PREGNANT, 29))).isEqualTo("WARNING");
        assertThat(severity(check(ibuprofen, PregnancyStatus.PREGNANT, 30))).isEqualTo("HIGH");
        assertThat(codes(check(paracetamol, PregnancyStatus.PREGNANT, 32))).doesNotContain("MED-04");
    }

    private static String severity(MedicationLine line) {
        return line.alerts().stream().filter(a -> a.ruleCode().equals("MED-04")).findFirst().orElseThrow().severity();
    }

    @Test
    void missingInformationMakesTheCheckIncompleteNeverSafe() {
        approve("MED-13", "MED-14");
        allergies("UNKNOWN", null);
        MedicationLine unknownAllergies = check(paracetamol, PregnancyStatus.NOT_PREGNANT, null);
        assertThat(unknownAllergies.result()).isEqualTo("CHECK_INCOMPLETE");
        assertThat(unknownAllergies.incomplete()).contains("allergy status unknown");

        allergies("NO_KNOWN_ALLERGIES", null);
        MedicationLine noWeeks = check(ibuprofen, PregnancyStatus.PREGNANT, null);
        assertThat(noWeeks.result()).isEqualTo("CHECK_INCOMPLETE");
        assertThat(noWeeks.incomplete()).contains("gestation weeks not recorded");

        MedicationLine pregnancyUnknown = check(ibuprofen, null, null); // a woman of child-bearing age, status not asked
        assertThat(pregnancyUnknown.incomplete()).contains("pregnancy status unknown");
    }

    @Test
    void rulesThatAreNotApprovedShowNothingButTheCheckIsStillMarkedIncomplete() {
        allergies("DOCUMENTED", "ibuprofen");
        var result = safety.evaluate(new MedicationRequest(patient, List.of(ibuprofen), PregnancyStatus.PREGNANT, 31));
        assertThat(result.demoMode()).isFalse();
        assertThat(result.lines().get(0).alerts()).isEmpty();
        assertThat(result.withheldRules()).contains("MED-01", "MED-04");
    }
}
