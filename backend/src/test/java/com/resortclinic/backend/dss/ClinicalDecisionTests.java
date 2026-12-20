package com.resortclinic.backend.dss;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import com.resortclinic.backend.dss.DssDtos.ClinicalRequest;
import com.resortclinic.backend.dss.DssDtos.ClinicalResult;
import com.resortclinic.backend.dss.DssEvaluation.DssAlert;
import com.resortclinic.backend.encounter.Encounter.PregnancyStatus;
import com.resortclinic.backend.encounter.EncounterDtos.VitalSignsDto;

import jakarta.persistence.EntityManager;

/**
 * The clinical rules around NEWS2: adults only (none under 16 or in pregnancy / recent pregnancy), dangerous single values
 * always alert, aggregate thresholds 5 and 7, incomplete scores still trigger, and repeats are merged unless worse.
 */
@SpringBootTest
@Transactional
class ClinicalDecisionTests {

    @Autowired private ClinicalDecisionService clinical;
    @Autowired private DssKnowledgeBase knowledgeBase;
    @Autowired private DssAlertLog log;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EntityManager entityManager;

    private Long patient;

    @BeforeEach
    void adultMan() {
        patient = jdbc.queryForObject("SELECT id FROM patients WHERE full_name = 'Ivan Petrov'", Long.class);
        person("MALE", 40);
        for (String code : List.of("CDS-01", "CDS-02", "CDS-03", "CDS-04", "CDS-05", "CDS-08", "CDS-09", "CDS-14")) {
            knowledgeBase.approve(code, knowledgeBase.rule(code).version(), null, "test review");
        }
    }

    private void person(String sex, int age) {
        jdbc.update("UPDATE patients SET sex = ?, date_of_birth = ?, allergy_status = 'NO_KNOWN_ALLERGIES', chronic_diseases = NULL "
                + "WHERE id = ?", sex, LocalDate.now().minusYears(age).minusDays(1), patient);
        entityManager.clear();
    }

    private static VitalSignsDto vitals(Integer rr, Integer spo2, Integer sbp, Integer pulse, String temp, String avpu) {
        return new VitalSignsDto(temp == null ? null : new BigDecimal(temp), sbp, 80, pulse, rr, spo2, null, avpu, false, null, List.of());
    }

    private ClinicalResult evaluate(VitalSignsDto v, PregnancyStatus pregnancy) {
        return clinical.evaluate(new ClinicalRequest(patient, v, pregnancy, null, null, null));
    }

    private static List<String> codes(ClinicalResult r) {
        return r.alerts().stream().map(DssAlert::ruleCode).toList();
    }

    @Test
    void ifrcFirstAidRuleFiresOnlyWhenApprovedAndOnlyFromTheSourceThresholds() {
        VitalSignsDto hot = vitals(22, 96, 115, 118, "40.6", "A");
        assertThat(codes(evaluate(hot, null))).doesNotContain("CDS-P04"); // pending (not demo): withheld
        assertThat(evaluate(hot, null).withheldRules()).contains("CDS-P04");
        knowledgeBase.approve("CDS-P04", knowledgeBase.rule("CDS-P04").version(), null, "test review");

        DssAlert heat = evaluate(hot, null).alerts().stream().filter(a -> a.ruleCode().equals("CDS-P04")).findFirst().orElseThrow();
        assertThat(heat.severity()).isEqualTo("HIGH");
        assertThat(heat.evidenceType()).isEqualTo("E");
        assertThat(heat.sourceSection()).contains("p. 446");
        assertThat(evaluate(vitals(22, 96, 115, 118, "40.6", "V"), null).alerts().stream()
                .filter(a -> a.ruleCode().equals("CDS-P04")).findFirst().orElseThrow().severity()).isEqualTo("CRITICAL");
        assertThat(codes(evaluate(vitals(22, 96, 115, 118, "40.0", "A"), null))).doesNotContain("CDS-P04"); // not above 40

        DssAlert anaphylaxis = clinical.evaluate(new ClinicalRequest(patient, null, null, null, null,
                "Suspected anaphylaxis after a bee sting")).alerts().stream()
                .filter(a -> a.ruleCode().equals("CDS-P04")).findFirst().orElseThrow();
        assertThat(anaphylaxis.match()).isEqualTo("POSSIBLE");
        assertThat(anaphylaxis.message()).contains("epinephrine");
    }

    @Test
    void aStableAdultGetsACompleteScoreAndNoAlert() {
        ClinicalResult r = evaluate(vitals(16, 97, 125, 72, "36.8", "A"), null);
        assertThat(r.news2().status()).isEqualTo("CALCULATED");
        assertThat(r.news2().total()).isZero();
        assertThat(codes(r)).doesNotContain("CDS-02", "CDS-03", "CDS-04");
    }

    @Test
    void oneDangerousValueAlwaysAlertsEvenWithALowTotal() {
        ClinicalResult r = evaluate(vitals(16, 97, 125, 135, "36.8", "A"), null); // pulse 135 scores 3
        assertThat(r.news2().total()).isEqualTo(3);
        assertThat(codes(r)).contains("CDS-02");
    }

    @Test
    void aggregateThresholds5And7() {
        assertThat(codes(evaluate(vitals(22, 94, 105, 95, "38.5", "A"), null))).contains("CDS-03"); // 2+1+1+1+1 = 6
        assertThat(codes(evaluate(vitals(25, 91, 95, 120, "39.5", "A"), null))).contains("CDS-04");
    }

    @Test
    void anIncompleteScoreIsShownAndStillTriggers() {
        ClinicalResult r = evaluate(vitals(25, 91, 95, null, null, "A"), null); // 3 + 3 + 2 already = 8
        assertThat(r.news2().status()).isEqualTo("INCOMPLETE");
        assertThat(codes(r)).contains("CDS-08", "CDS-04");
    }

    @Test
    void noNews2UnderSixteenOrInPregnancyOrRecentPregnancy() {
        person("MALE", 15);
        ClinicalResult child = evaluate(vitals(25, 91, 95, 120, "39.5", "A"), null);
        assertThat(child.news2().status()).isEqualTo("NOT_APPLICABLE");
        assertThat(codes(child)).contains("CDS-05").doesNotContain("CDS-04");

        person("FEMALE", 30);
        assertThat(evaluate(vitals(16, 97, 125, 72, "36.8", "A"), PregnancyStatus.PREGNANT).news2().status()).isEqualTo("NOT_APPLICABLE");
        assertThat(evaluate(vitals(16, 97, 125, 72, "36.8", "A"), PregnancyStatus.RECENTLY_PREGNANT).news2().status())
                .isEqualTo("NOT_APPLICABLE");
        ClinicalResult unknown = evaluate(vitals(16, 97, 125, 72, "36.8", "A"), null);
        assertThat(unknown.pregnancyStatusUsed()).isEqualTo("UNKNOWN");
        assertThat(unknown.news2().note()).contains("Pregnancy status unknown");
    }

    @Test
    void aRepeatIsMergedButAWorsePatientIsAlertedAgain() {
        ClinicalResult first = evaluate(vitals(25, 91, 95, 120, "39.5", "A"), null);
        log.record(patient, null, first.alerts(), Map.of(), null);

        DssAlert same = evaluate(vitals(25, 91, 95, 120, "39.5", "A"), null).alerts().stream()
                .filter(a -> a.ruleCode().equals("CDS-04")).findFirst().orElseThrow();
        assertThat(same.repeatNote()).startsWith("Already alerted");
        assertThat(same.severity()).isEqualTo("INFO");

        DssAlert worse = evaluate(vitals(25, 91, 95, 135, "39.5", "C"), null).alerts().stream()
                .filter(a -> a.ruleCode().equals("CDS-04")).findFirst().orElseThrow();
        assertThat(worse.repeatNote()).startsWith("Worse than");
        assertThat(worse.severity()).isNotEqualTo("INFO");
    }

    @Test
    void withoutApprovalNoScoreIsShown() {
        knowledgeBase.change("CDS-01", knowledgeBase.rule("CDS-01").version(), null, null, null, "re-review");
        ClinicalResult r = evaluate(vitals(25, 91, 95, 120, "39.5", "A"), null);
        assertThat(r.news2().status()).isEqualTo("WITHHELD");
        assertThat(r.withheldRules()).contains("CDS-01");
    }
}
