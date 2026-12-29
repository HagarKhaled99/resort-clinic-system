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
        // only the allergy warning the clinic always had; no rule waiting for approval speaks
        assertThat(codes(result.lines().get(0))).containsExactly(MedicationSafetyService.ALLERGY);
        assertThat(result.withheldRules()).contains("MED-01", "MED-04");
    }

    // ---------- medicines outside the stock ----------

    private MedicationLine typed(String name, String activeIngredient) {
        return safety.evaluate(new MedicationRequest(patient, null, PregnancyStatus.NOT_PREGNANT, null, List.of(
                new DssDtos.MedicineInput("row-1", null, name, activeIngredient, null, null)))).lines().get(0);
    }

    @Test
    void penicillinAllergyWarnsAboutEveryTypedPenicillinWithoutAnyApprovedRule() {
        allergies("DOCUMENTED", "Penicillin");
        for (String name : List.of("Augmentin 625 mg tablets", "penicillin V", "AMOXICILLIN 500mg", "Dicloxacillin", "amoxicillin + clavulanic acid")) {
            MedicationLine line = typed(name, null);
            assertThat(codes(line)).as(name).contains(MedicationSafetyService.ALLERGY);
            assertThat(line.alerts().get(0).severity()).isEqualTo("CRITICAL");
            assertThat(line.result()).isEqualTo("ISSUES_FOUND");
            assertThat(line.key()).isEqualTo("row-1");
        }
        assertThat(codes(typed("Azithromycin 500 mg", null))).doesNotContain(MedicationSafetyService.ALLERGY);
    }

    @Test
    void anAllergyToOneMedicineWarnsAboutItsClassAndSulfaIsNotTrimethoprim() {
        allergies("DOCUMENTED", "Augmentin");
        assertThat(codes(typed("ampicillin", null))).contains(MedicationSafetyService.ALLERGY);
        allergies("DOCUMENTED", "sulfa drugs");
        assertThat(codes(typed("Bactrim", null))).contains(MedicationSafetyService.ALLERGY);
        assertThat(codes(typed("trimethoprim", null))).doesNotContain(MedicationSafetyService.ALLERGY);
        allergies("DOCUMENTED", "aspirin");
        assertThat(codes(typed("Voltaren", null))).contains(MedicationSafetyService.ALLERGY);
    }

    @Test
    void anUnknownMedicineIsNeverShownAsSafe() {
        allergies("DOCUMENTED", "Penicillin");
        MedicationLine line = typed("Zyxomol forte", null);
        assertThat(line.result()).isEqualTo("CHECK_INCOMPLETE");
        assertThat(line.safetyNotice()).isEqualTo("Medication safety check incomplete – doctor review required.");
        assertThat(line.identification().status()).isIn("NOT_IDENTIFIED", "UNAVAILABLE");
        assertThat(line.ingredients()).isEmpty();

        // the doctor names the active ingredient: checked with it, still marked as not verified
        MedicationLine helped = typed("Zyxomol forte", "amoxicillin");
        assertThat(helped.identification().status()).isEqualTo("DOCTOR_ENTERED");
        assertThat(codes(helped)).contains(MedicationSafetyService.ALLERGY);
        assertThat(helped.safetyNotice()).isNotNull();
    }

    @Test
    void aWrongActiveIngredientIsReportedAndBothAreChecked() {
        allergies("DOCUMENTED", "Penicillin");
        MedicationLine line = typed("Augmentin", "paracetamol");
        assertThat(line.incomplete()).anyMatch(i -> i.contains("does not match the catalogue"));
        assertThat(codes(line)).contains(MedicationSafetyService.ALLERGY);
    }

    @Test
    void aTypedMedicineIsComparedWithTheMedicinesAlreadyOnThePrescription() {
        approve("MED-07", "MED-08");
        var result = safety.evaluate(new MedicationRequest(patient, null, PregnancyStatus.NOT_PREGNANT, null, List.of(
                new DssDtos.MedicineInput("a", ibuprofen, null, null, null, null),
                new DssDtos.MedicineInput("b", null, "Advil", null, null, null),
                new DssDtos.MedicineInput("c", null, "naproxen", null, null, null))));
        assertThat(codes(result.lines().get(1))).contains("MED-07", "MED-08");
        assertThat(codes(result.lines().get(2))).contains("MED-08").doesNotContain("MED-07");
    }

    // ---------- product labels of medicines outside the stock (openFDA, V46) ----------

    /** Short sentences of the real label structure; no test calls openFDA. */
    private void label(String ingredient, String contraindications, String interactions) {
        jdbc.update("INSERT INTO drug_label_texts (label_key, status, title, setid, label_date, contraindications, boxed_warning, interactions, retrieved_on) "
                + "VALUES (?, 'FOUND', ?, 'test-label', '2026-12-01', ?, '', ?, ?)", ingredient + "|ANY", ingredient.toUpperCase() + " (oral)",
                contraindications, interactions, LocalDate.now());
    }

    private static DssAlert first(MedicationLine line, String code) {
        return line.alerts().stream().filter(a -> a.ruleCode().equals(code)).findFirst().orElseThrow();
    }

    @Test
    void theLabelOfAnOutsideMedicineIsSearchedForTheOtherMedicineAndItsGroup() {
        approve("MED-15");
        label("naproxen", "4 CONTRAINDICATIONS Known hypersensitivity.", "7 DRUG INTERACTIONS Anticoagulants: Naproxen and anticoagulants have a synergistic effect on bleeding. Antacids: No significant interaction.");
        jdbc.update("UPDATE patients SET current_medicines = 'warfarin 5 mg daily' WHERE id = ?", patient);
        entityManager.clear();
        MedicationLine line = typed("naproxen", null);
        DssAlert alert = first(line, "MED-15");
        assertThat(alert.severity()).isEqualTo("WARNING");
        assertThat(alert.match()).isEqualTo("POSSIBLE");
        assertThat(alert.message()).contains("synergistic effect on bleeding", "Drug interactions", "2026-12-01");
        assertThat(line.labelMatch()).isEqualTo("LABEL_TEXT");
        assertThat(line.safetyNotice()).isNotNull();   // a word search never makes a medicine "checked"
    }

    @Test
    void theContraindicationsAreComparedWithTheRecordAndPregnancy() {
        approve("MED-16");
        label("naproxen", "4 CONTRAINDICATIONS Naproxen is contraindicated in patients with a history of asthma after aspirin. It must not be used in pregnancy.", "");
        assertThat(codes(typed("naproxen", null))).doesNotContain("MED-16");
        jdbc.update("UPDATE patients SET chronic_diseases = 'Mild asthma' WHERE id = ?", patient);
        entityManager.clear();
        assertThat(first(typed("naproxen", null), "MED-16").message()).contains("mild asthma", "history of asthma after aspirin");
    }

    @Test
    void labelRulesWaitForApprovalAndNoLabelIsSaidOpenly() {
        label("naproxen", "4 CONTRAINDICATIONS Asthma.", "");
        jdbc.update("UPDATE patients SET chronic_diseases = 'Asthma' WHERE id = ?", patient);
        entityManager.clear();
        assertThat(codes(typed("naproxen", null))).doesNotContain("MED-16");
        assertThat(typed("naproxen", null).result()).isEqualTo("CHECK_INCOMPLETE");
        assertThat(typed("Dicloxacillin", null).labelMatch()).isEqualTo("NO_LABEL");
    }

    /** The drug-drug interaction of the demo: warfarin at home, ibuprofen from the clinic's stock. */
    @Test
    void aStockMedicineIsComparedWithTheMedicinesThePatientAlreadyTakes() {
        approve("MED-09");
        assertThat(codes(check(ibuprofen, null, null))).doesNotContain("MED-09");
        jdbc.update("UPDATE patients SET current_medicines = 'Warfarin 5 mg, bisoprolol 2.5 mg' WHERE id = ?", patient);
        entityManager.clear();
        DssAlert alert = first(check(ibuprofen, null, null), "MED-09");
        assertThat(alert.severity()).isEqualTo("WARNING");
        assertThat(alert.message()).contains("warfarin", "bleeding");
        assertThat(codes(check(paracetamol, null, null))).doesNotContain("MED-10");
    }
}
