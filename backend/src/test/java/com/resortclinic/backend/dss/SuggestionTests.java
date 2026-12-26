package com.resortclinic.backend.dss;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import com.resortclinic.backend.dss.DssDtos.Suggestion;
import com.resortclinic.backend.dss.DssDtos.SuggestionRequest;
import com.resortclinic.backend.encounter.EncounterDtos.VitalSignsDto;

/** Suggested diagnoses and investigations: only from approved rules, explained, and silent when the findings do not fit. */
@SpringBootTest
@Transactional
class SuggestionTests {

    @Autowired private SuggestionService service;
    @Autowired private DssKnowledgeBase knowledgeBase;
    @Autowired private JdbcTemplate jdbc;

    private Long patient;

    @BeforeEach
    void setUp() {
        patient = jdbc.queryForObject("SELECT id FROM patients WHERE full_name = 'Ivan Petrov'", Long.class);
        jdbc.update("UPDATE patients SET date_of_birth = ? WHERE id = ?", LocalDate.now().minusYears(30), patient);
    }

    private DssDtos.SuggestionResult ask(VitalSignsDto vitals, String... findings) {
        return service.evaluate(new SuggestionRequest(patient, List.of(findings), vitals));
    }

    private void approve(String code) {
        knowledgeBase.approve(code, knowledgeBase.rule(code).version(), null, "test review");
    }

    @Test
    void everyRuleStartsPendingWithASourceAndSuggestsNothingBeforeApproval() {
        List<DssRule> rules = knowledgeBase.rules().values().stream().filter(r -> r.code().startsWith("SUG-")).toList();
        assertThat(rules).hasSize(42).allSatisfy(r -> {
            assertThat(r.approvalStatus()).isEqualTo("PENDING");
            assertThat(r.sourceUrl()).startsWith("https://");
            assertThat(r.parameters().path("limitations").asString()).isNotBlank();
        });
        var result = ask(null, "Ankle injury", "Unable to bear weight");
        assertThat(result.suggestions()).isEmpty();
        assertThat(result.withheldRules()).contains("SUG-01");
    }

    @Test
    void anAnkleInjurySuggestsAnXrayOnlyWithTheOttawaFindings() {
        approve("SUG-01");
        List<Suggestion> s = ask(null, "Injury", "Local: left ankle", "Unable to bear weight").suggestions();
        assertThat(s).extracting(Suggestion::kind).containsExactly("DIAGNOSIS", "INVESTIGATION");
        assertThat(s.get(1).category()).isEqualTo("XRAY");
        assertThat(s.get(1).findings()).contains("ankle", "unable to bear weight");
        assertThat(s.get(1).missing()).isNotEmpty();
        assertThat(s.get(1).source()).contains("Ottawa");
        assertThat(ask(null, "Injury", "Local: left ankle").suggestions()).isEmpty();
    }

    @Test
    void recordedValuesCountDeniedFindingsDoNotAndMissingValuesAreNamed() {
        approve("SUG-06");
        assertThat(ask(null, "Sore throat, no fever").suggestions()).isEmpty();
        VitalSignsDto hot = new VitalSignsDto(new BigDecimal("38.4"), null, null, null, null, null, null);
        assertThat(ask(hot, "Sore throat").suggestions()).isNotEmpty();
        assertThat(ask(null, "Sore throat", "Fever").suggestions().get(0).missing()).contains("Not recorded: temperature");
    }

    @Test
    void theAgeLimitOfARuleIsKept() {
        approve("SUG-05");
        assertThat(ask(null, "Head injury", "vomited twice").suggestions()).isNotEmpty();
        jdbc.update("UPDATE patients SET date_of_birth = ? WHERE id = ?", LocalDate.now().minusYears(9), patient);
        assertThat(service.evaluate(new SuggestionRequest(anotherChild(), List.of("Head injury", "vomited twice"), null)).suggestions()).isEmpty();
    }

    @Autowired private ClinicalWords words;

    /** The word list must not translate a rule's own words away: whoever writes them exactly must be understood. */
    @Test
    void everyTermOfEveryRuleIsStillFoundAfterReading() {
        List<String> lost = new java.util.ArrayList<>();
        for (DssRule rule : knowledgeBase.rules().values()) {
            if (!rule.code().startsWith("SUG-")) continue;
            var p = rule.parameters();
            List<tools.jackson.databind.JsonNode> groups = new java.util.ArrayList<>(List.of(p.path("none"), p.path("supports")));
            p.path("all").forEach(groups::add);
            p.path("atLeast").path("groups").forEach(groups::add);
            for (var g : groups) {
                List<String> terms = new java.util.ArrayList<>();
                g.forEach(t -> terms.add(t.asString()));
                for (String t : terms) {
                    if (t.startsWith("@")) continue;
                    String read = words.read(t.trim() + " ", List.of()).text();
                    if (terms.stream().noneMatch(x -> SuggestionService.mentions(read, x))) lost.add(rule.code() + ": " + t + " -> " + read);
                }
            }
        }
        assertThat(lost).isEmpty();
    }

    // ---------- the rules of V45 ----------

    private void approveAll() {
        knowledgeBase.rules().keySet().stream().filter(c -> c.startsWith("SUG-")).toList().forEach(this::approve);
    }

    private List<String> labels(VitalSignsDto vitals, String... findings) {
        return ask(vitals, findings).suggestions().stream().map(Suggestion::label).toList();
    }

    private void record(String column, String value) {
        jdbc.update("UPDATE patients SET " + column + " = ? WHERE id = ?", value, patient);
        em.clear();
    }

    @Test
    void typicalVisitsLeadToTheDiagnosisAndTestsOfTheirSource() {
        approveAll();
        assertThat(labels(null, "Fever", "flank pain", "Vomiting")).contains("Pyelonephritis (kidney infection)", "Urine culture");
        assertThat(labels(null, "left leg is swollen and painful after a long flight")).contains("Deep vein thrombosis (DVT)", "D-dimer", "Doppler ultrasound leg");
        assertThat(labels(null, "Headache", "Fever", "neck stiffness")).contains("Bacterial meningitis", "Blood culture");
        assertThat(labels(null, "face is drooping, slurred speech")).contains("Stroke", "CT head");
        assertThat(labels(null, "ear pain after swimming")).contains("Otitis externa").doesNotContain("Acute otitis media");
        assertThat(labels(null, "Fever", "joint pain, muscle aches, back from a dengue area")).contains("Dengue fever");
        assertThat(labels(null, "Fever", "joint pain")).doesNotContain("Dengue fever");
        assertThat(labels(null, "RUQ pain")).contains("Gallstones / gallbladder inflammation", "Liver function tests");
    }

    @Test
    void ordinaryNormalFindingsSuggestNothing() {
        approveAll();
        assertThat(labels(null, "Clear, equal air entry", "S1 + S2 normal, no murmur", "Soft, non-tender",
                "Conscious, oriented, no focal deficit", "No abnormal findings")).isEmpty();
    }

    @Test
    void emergenciesComeFirstAndTheSameTestIsListedOnce() {
        approveAll();
        List<Suggestion> s = ask(null, "Cough", "Crackles", "Fever", "stiff neck", "Headache", "flank pain", "4–7 days").suggestions();
        assertThat(s.get(0).urgent()).isTrue();
        assertThat(s.get(0).label()).isEqualTo("Bacterial meningitis");
        List<Suggestion> cbc = s.stream().filter(x -> x.label().startsWith("Complete blood count")).toList();
        assertThat(cbc).hasSize(1);
        assertThat(cbc.get(0).alsoFor()).isNotEmpty();
    }

    @Test
    void moreSignsOfTheSameProblemAreShownAsReasonsButNeverNeeded() {
        approveAll();
        assertThat(ask(null, "Chest pain").suggestions().get(0).findings()).containsExactly("chest pain");
        Suggestion heart = ask(null, "Chest pain", "no nausea", "sweating, pain spreading to the left arm").suggestions().get(0);
        assertThat(heart.label()).isEqualTo("Acute coronary syndrome");
        assertThat(heart.findings()).containsExactly("chest pain", "sweating", "spreading to");
        assertThat(labels(null, "sweating", "Nausea")).doesNotContain("Acute coronary syndrome");
        // two rules for the same problem: the reasons of both
        Suggestion urine = ask(null, "Burning when urinating", "frequent urination").suggestions().get(0);
        assertThat(urine.findings()).contains("burning when urinating", "frequent urination");
    }

    @Test
    void theCentorScoreNeedsThreePointsAndAWrittenNoCough() {
        approve("SUG-14");
        assertThat(labels(null, "Sore throat", "Fever", "white patches")).isEmpty();
        assertThat(labels(null, "Sore throat", "Fever", "white patches", "no cough")).contains("Rapid strep A test");
        assertThat(labels(null, "Sore throat", "Fever", "white patches", "Cough")).isEmpty();
    }

    @Test
    void thePatientsRecordCounts() {
        approve("SUG-41");
        approve("SUG-36");
        assertThat(labels(null, "sweating and shaking")).isEmpty();
        record("chronic_diseases", "Type 2 diabetes");
        record("current_medicines", "Insulin glargine");
        List<Suggestion> s = ask(null, "sweating and shaking").suggestions();
        assertThat(s).extracting(Suggestion::label).contains("Blood glucose");
        assertThat(s.get(0).findings()).contains("in the record: diabetes");
        assertThat(s.get(0).context()).contains("Insulin is among the current medicines.");
        record("sex", "MALE");
        assertThat(labels(null, "lower abdominal pain", "fainting")).isEmpty();
        record("sex", "FEMALE");
        assertThat(labels(null, "lower abdominal pain", "fainting")).contains("Pregnancy test (urine)");
    }

    @Test
    void arabicAndSpellingMistakesAreUnderstoodAndShown() {
        approveAll();
        assertThat(labels(null, "عنده حرارة وألم في الجنب وترجيع")).contains("Pyelonephritis (kidney infection)");
        assertThat(labels(null, "إسهال بدون دم في البراز")).contains("Acute gastroenteritis").doesNotContain("Bacterial gastroenteritis");
        assertThat(labels(null, "حرقان في البول")).contains("Urinary tract infection");
        var typo = ask(null, "Fever", "flank pain and vomitting");
        assertThat(typo.suggestions()).extracting(Suggestion::label).contains("Urine culture");
        assertThat(typo.understood()).contains(new ClinicalWords.Understood("vomitting", "vomiting"));
    }

    @Autowired private jakarta.persistence.EntityManager em;

    private Long anotherChild() {
        em.clear();
        return patient;
    }
}
