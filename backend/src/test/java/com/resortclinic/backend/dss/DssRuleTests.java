package com.resortclinic.backend.dss;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.resortclinic.backend.dss.DssEvaluation.DssAlert;

import tools.jackson.databind.JsonNode;

/**
 * The knowledge base and NEWS2 (CDS-01): every band edge of RCP 2017 Chart 1, incomplete measurements (RCP additional
 * guidance 2020), Scale 2 never chosen automatically, and the approval workflow (pending rules never alert outside demo).
 */
@SpringBootTest
@Transactional
class DssRuleTests {

    @Autowired private DssKnowledgeBase knowledgeBase;
    @Autowired private JdbcTemplate jdbc;

    private JsonNode bands;
    private JsonNode limits;

    @BeforeEach
    void loadRules() {
        bands = knowledgeBase.rule("CDS-01").parameters();
        limits = knowledgeBase.rule("CDS-10").parameters();
    }

    private static News2.Input vitals(Integer rr, Integer spo2, Boolean oxygen, Integer sbp, Integer pulse, String avpu,
                                      String temp, Integer scale) {
        return new News2.Input(rr, spo2, oxygen, sbp, pulse, avpu, temp == null ? null : new BigDecimal(temp), scale, Set.of());
    }

    private int part(News2.Input in, String parameter) {
        return News2.score(in, bands, limits).parts().stream().filter(p -> p.parameter().equals(parameter)).findFirst()
                .orElseThrow().score();
    }

    private int rr(int v) { return part(vitals(v, 97, false, 120, 70, "A", "37.0", null), "rr"); }
    private int spo2(int v) { return part(vitals(16, v, false, 120, 70, "A", "37.0", null), "spo2"); }
    private int sbp(int v) { return part(vitals(16, 97, false, v, 70, "A", "37.0", null), "sbp"); }
    private int pulse(int v) { return part(vitals(16, 97, false, 120, v, "A", "37.0", null), "pulse"); }
    private int temp(String v) { return part(vitals(16, 97, false, 120, 70, "A", v, null), "temp"); }

    @Test
    void everyRuleStartsPendingWithItsSource() {
        List<String> changed = List.of("CDS-P04", "SUG-05", "SUG-06", "SUG-07", "SUG-08", "SUG-10", "SUG-12", "SUG-13", "SUG-37",
                "SUG-21", "SUG-28", "SUG-32", "SUG-34", "SUG-35", "SUG-36", "SUG-41", "SUG-42");
        List<String> changedTwice = List.of("SUG-05", "SUG-12", "SUG-13");
        assertThat(knowledgeBase.rules()).isNotEmpty();
        knowledgeBase.rules().values().forEach(r -> {
            assertThat(r.approvalStatus()).as(r.code()).isEqualTo("PENDING");
            assertThat(r.approved()).as(r.code()).isFalse();
            // E = taken from a source: the source must be named and was actually read. O (operational) and X (team's
            // experimental threshold) make no medical claim from a source; NONE = source not accessible, no logic.
            if (r.evidenceType().startsWith("E")) { // E or E+X (not NONE)
                assertThat(r.sourceTitle()).as(r.code()).isNotBlank();
                assertThat(r.sourceStatus()).as(r.code()).isEqualTo("RETRIEVED");
            }
            if (r.evidenceType().equals("NONE")) assertThat(r.sourceStatus()).as(r.code()).isEqualTo("NOT_ACCESSIBLE");
            // a change = version 2, still pending: CDS-P04 (IFRC 2025 PDF, V28), limits text or "emergency" (V45), supporting signs (V47), refined (V48)
            assertThat(r.version()).as(r.code()).isEqualTo(r.code().equals("SUG-10") ? 4 : changedTwice.contains(r.code()) ? 3 : changed.contains(r.code()) ? 2 : 1);
        });
    }

    @Test
    void respirationRateBandEdges() {
        assertThat(List.of(rr(8), rr(9), rr(11), rr(12), rr(20), rr(21), rr(24), rr(25))).containsExactly(3, 1, 1, 0, 0, 2, 2, 3);
    }

    @Test
    void spo2Scale1BandEdges() {
        assertThat(List.of(spo2(91), spo2(92), spo2(93), spo2(94), spo2(95), spo2(96))).containsExactly(3, 2, 2, 1, 1, 0);
    }

    @Test
    void systolicPulseAndTemperatureBandEdges() {
        assertThat(List.of(sbp(90), sbp(91), sbp(100), sbp(101), sbp(110), sbp(111), sbp(219), sbp(220)))
                .containsExactly(3, 2, 2, 1, 1, 0, 0, 3);
        assertThat(List.of(pulse(40), pulse(41), pulse(50), pulse(51), pulse(90), pulse(91), pulse(110), pulse(111), pulse(130), pulse(131)))
                .containsExactly(3, 1, 1, 0, 0, 1, 1, 2, 2, 3);
        assertThat(List.of(temp("35.0"), temp("35.1"), temp("36.0"), temp("36.1"), temp("38.0"), temp("38.1"), temp("39.0"), temp("39.1")))
                .containsExactly(3, 1, 1, 0, 0, 1, 1, 2);
    }

    @Test
    void oxygenAndNewConfusionScore() {
        News2.Result r = News2.score(vitals(16, 97, true, 120, 70, "C", "37.0", null), bands, limits);
        assertThat(r.total()).isEqualTo(2 + 3);
        assertThat(r.redScores()).extracting(News2.Part::parameter).containsExactly("consciousness");
    }

    @Test
    void aMissingMeasurementStillGivesAScoreMarkedIncomplete() {
        News2.Result r = News2.score(vitals(25, 97, false, 120, 70, "A", null, null), bands, limits);
        assertThat(r.complete()).isFalse();
        assertThat(r.missing()).containsExactly("Temperature");
        assertThat(r.total()).isEqualTo(3); // still scored – and a single 3 is a red score
        assertThat(r.redScores()).hasSize(1);
    }

    @Test
    void aMeasurementNotObtainableDespiteEquipmentIsReported() {
        News2.Input in = new News2.Input(16, null, false, 120, 70, "A", new BigDecimal("37.0"), null, Set.of("spo2"));
        assertThat(News2.score(in, bands, limits).unobtainable()).extracting(News2.Part::parameter).containsExactly("spo2");
    }

    @Test
    void scale2IsNeverChosenAutomatically() {
        assertThat(News2.score(vitals(16, 88, false, 120, 70, "A", "37.0", null), bands, limits).scale()).isEqualTo(1);
        assertThat(spo2(88)).isEqualTo(3); // Scale 1 unless the clinician selects Scale 2
        assertThat(part(vitals(16, 88, false, 120, 70, "A", "37.0", 2), "spo2")).isZero();
    }

    @Test
    void dangerousValuesAreScoredNotDiscardedOnlyImpossibleOnesAre() {
        assertThat(pulse(180)).isEqualTo(3);
        News2.Result r = News2.score(vitals(16, 97, false, 120, 900, "A", "37.0", null), bands, limits);
        assertThat(r.impossible()).extracting(News2.Part::parameter).containsExactly("pulse");
    }

    @Test
    void aPendingRuleNeverAlertsOutsideTheDemoEnvironment() {
        DssEvaluation production = new DssEvaluation(knowledgeBase.rules(), false);
        List<DssAlert> alerts = new ArrayList<>();
        assertThat(production.emit(alerts, "CDS-02", null, "m", null, null, null)).isNull();
        assertThat(alerts).isEmpty();
        assertThat(production.withheld()).contains("CDS-02");

        DssEvaluation demo = new DssEvaluation(knowledgeBase.rules(), true);
        DssAlert shown = demo.emit(alerts, "CDS-02", null, "m", null, null, null);
        assertThat(shown).isNotNull();
        assertThat(shown.pendingApproval()).isTrue(); // labelled as not approved
    }

    @Test
    void anApprovedRuleAlertsAndARejectedRuleNeverDoesEvenInTheDemo() {
        knowledgeBase.approve("CDS-02", 1, null, "Checked against RCP Chart 1");
        List<DssAlert> alerts = new ArrayList<>();
        assertThat(new DssEvaluation(knowledgeBase.rules(), false).emit(alerts, "CDS-02", null, "m", null, null, null)).isNotNull();

        knowledgeBase.reject("CDS-03", 1, null, "Not for this clinic");
        assertThat(new DssEvaluation(knowledgeBase.rules(), true).emit(alerts, "CDS-03", null, "m", null, null, null)).isNull();
    }

    @Test
    void changingAnApprovedRuleMakesItPendingAgainWithItsHistory() {
        knowledgeBase.approve("SUR-01", 1, null, "ok");
        assertThat(knowledgeBase.rule("SUR-01").approved()).isTrue();
        DssRule changed = knowledgeBase.change("SUR-01", 1, null, "{\"minCases\":4}", null, "stricter");
        assertThat(changed.version()).isEqualTo(2);
        assertThat(changed.approvalStatus()).isEqualTo("PENDING");
        assertThat(changed.approved()).isFalse();
        assertThat(knowledgeBase.history("SUR-01")).extracting(DssKnowledgeBase.HistoryEntry::action)
                .contains("APPROVED", "CHANGED");
        // approving the old version by mistake is refused
        assertThatThrownBy(() -> knowledgeBase.approve("SUR-01", 1, null, "late")).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> knowledgeBase.change("SUR-01", 2, null, "[1,2]", null, "x")).isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void aRuleWithoutAnAccessibleSourceCannotBeApproved() {
        String code = jdbc.queryForObject("SELECT code FROM dss_rules WHERE evidence_type = 'NONE' ORDER BY id LIMIT 1", String.class);
        assertThatThrownBy(() -> knowledgeBase.approve(code, 1, null, "x")).isInstanceOf(ResponseStatusException.class);
        assertThat(new DssEvaluation(knowledgeBase.rules(), true).usable(code)).isFalse();
    }

    @Test
    void theDemoModeNeedsTheSettingAndTheDemoDataMarker() {
        // tests run without the demo migrations: even if the setting were on, there is no DEMO_DATA marker
        assertThat(knowledgeBase.demoMode()).isFalse();
        assertThat(new DssKnowledgeBase(jdbc, null, true, false).demoMode()).isFalse();
    }

    @Test
    void theTrialShowsPendingRulesButNeverApprovesThemAndKeepsRejectedOnesSilent() {
        DssKnowledgeBase trial = new DssKnowledgeBase(jdbc, new tools.jackson.databind.ObjectMapper(), false, true);
        assertThat(trial.demoMode()).isTrue();
        assertThat(trial.demoEnvironment()).isFalse(); // the rules page keeps Approve / Reject
        assertThat(trial.rule("SUG-01").approved()).isFalse();
        assertThat(trial.evaluation().usable("SUG-01")).isTrue();
        trial.reject("SUG-01", trial.rule("SUG-01").version(), null, "wrong");
        assertThat(trial.evaluation().usable("SUG-01")).isFalse();
    }
}
