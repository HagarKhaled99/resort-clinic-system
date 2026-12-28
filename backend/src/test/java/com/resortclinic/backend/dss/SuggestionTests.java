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
            p.path("levels").forEach(l -> l.path("all").forEach(groups::add));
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

    // ---------- refined rules (V48): the scenarios of the review of 28 Dec 2026 ----------

    private static final String DKA = "Diabetic ketoacidosis (DKA)";
    private static final String HIGH_SUGAR = "High blood sugar (DKA not ruled out)";

    private Suggestion find(String label, VitalSignsDto vitals, String... findings) {
        return ask(vitals, findings).suggestions().stream().filter(s -> s.label().equals(label)).findFirst()
                .orElseThrow(() -> new AssertionError(label + " not in " + labels(vitals, findings)));
    }

    private static VitalSignsDto vitals(String temperature, String consciousness) {
        return new VitalSignsDto(new BigDecimal(temperature), null, null, null, null, null, null, consciousness, null, null, null);
    }

    @Test
    void urinarySymptomsWithFeverAndFlankPainAreAKidneyInfectionNotKetoacidosis() {
        approveAll();
        String[] visit = {"Burning when urinating", "frequent urination", "Fever", "flank pain", "Vomiting", "abdominal pain"};
        List<Suggestion> s = ask(vitals("39.2", null), visit).suggestions();
        assertThat(s).extracting(Suggestion::label).contains("Pyelonephritis (kidney infection)", "Urinary tract infection", "Urine culture").doesNotContain(DKA);
        assertThat(s).noneMatch(Suggestion::urgent);
        Suggestion kidney = find("Pyelonephritis (kidney infection)", vitals("39.2", null), visit);
        assertThat(kidney.findings()).contains("flank pain", "vomiting").anyMatch(f -> f.contains("fever") && f.contains("temperature 39.2"));
        assertThat(kidney.findings()).filteredOn(f -> f.contains("fever") || f.contains("temperature")).hasSize(1);
        assertThat(s).filteredOn(x -> x.label().equals("Urinalysis")).hasSize(1);
    }

    @Test
    void frequentUrinationWithAbdominalPainOnlyAsksForSugarAndKetones() {
        approveAll();
        String[] visit = {"frequent urination", "abdominal pain"};
        assertThat(labels(null, visit)).contains(HIGH_SUGAR, "Blood glucose", "Ketones (urine or blood)").doesNotContain(DKA, "Venous blood gas (hospital)");
        Suggestion s = find(HIGH_SUGAR, null, visit);
        assertThat(s.urgent()).isFalse();
        assertThat(s.missing()).contains("Not recorded: blood sugar", "Not recorded: ketones", "Not recorded: blood pH", "Not written: diabetes");
        assertThat(s.limitations()).contains("not ruled out");
        assertThat(find(HIGH_SUGAR, null, "frequent urination", "abdominal pain", "no diabetes").absent()).contains("no diabetes");
    }

    @Test
    void strongerFindingsMakeKetoacidosisAnEmergency() {
        approveAll();
        assertThat(find(DKA, null, "thirst", "vomiting", "Kussmaul breathing").urgent()).isTrue();
        assertThat(labels(null, "glucose 380 mg/dL", "ketones 4.2 mmol/L").get(0)).isEqualTo(DKA);
        assertThat(labels(null, "blood sugar 21 mmol/L, urine ketones +++")).contains(DKA);
        assertThat(labels(null, "thirst, venous pH 7.12")).contains(DKA);
        record("chronic_diseases", "Type 1 diabetes");
        Suggestion s = find(DKA, null, "frequent urination", "abdominal pain", "Vomiting");
        assertThat(s.urgent()).isTrue();
        assertThat(s.action()).contains("urgent transfer");
        assertThat(s.notes()).isNotEmpty();
        assertThat(labels(null, "frequent urination", "abdominal pain")).contains("Venous blood gas (hospital)").doesNotContain(HIGH_SUGAR);
        // measured ketones below the limit of the report: to check, no longer the emergency
        assertThat(labels(null, "frequent urination", "vomiting", "ketones 0.3 mmol/L")).contains(HIGH_SUGAR).doesNotContain(DKA);
    }

    @Test
    void laboratoryValuesAreReadOnlyWhenTheyAreClear() {
        assertThat(SuggestionService.labs("glucose 380 mg/dl, hco3 12")).containsEntry("labGlucose", 380d).containsEntry("labBicarbonate", 12d);
        assertThat(SuggestionService.labs("glucose: 11.1 mmol/l")).containsEntry("labGlucose", 200d);
        assertThat(SuggestionService.labs("urine ph 6.0, ketones negative, glucose 9 mmol/l")).containsOnlyKeys("labGlucose");
        assertThat(SuggestionService.labs("glucose 20")).containsOnlyKeys("labGlucose?");
        assertThat(SuggestionService.labs("urine strip: glucose 3+, ketones 2+")).containsOnlyKeys("labUrineKetones");
        approveAll();
        assertThat(find(HIGH_SUGAR, null, "thirst", "vomiting", "glucose 20").missing()).anyMatch(m -> m.contains("with its unit"));
        assertThat(labels(null, "burning when urinating", "urine pH 6.0", "frequent urination", "abdominal pain")).doesNotContain(DKA);
    }

    @Test
    void anSglt2MedicineIsARiskFactor() {
        approveAll();
        assertThat(labels(null, "Vomiting")).doesNotContain(HIGH_SUGAR);
        record("current_medicines", "Dapagliflozin 10 mg");
        assertThat(find(HIGH_SUGAR, null, "Vomiting").context()).anyMatch(c -> c.contains("nearly normal blood sugar"));
    }

    @Test
    void meningitisRedFlagsCountEachFindingOnce() {
        approveAll();
        Suggestion all = find("Bacterial meningitis", vitals("39.4", "C"), "Fever", "Headache", "neck stiffness", "confused");
        assertThat(all.urgent()).isTrue();
        assertThat(all.findings()).hasSize(4);
        assertThat(all.notes()).anyMatch(n -> n.contains("1.1.4"));
        assertThat(all.action()).contains("transfer to a hospital now");
        // without all four it is still suspected, but not called "all red flags"; what is absent or unknown is said
        Suggestion some = find("Bacterial meningitis", vitals("36.8", "A"), "Headache", "neck stiffness", "no fever");
        assertThat(some.urgent()).isTrue();
        assertThat(some.notes()).isEmpty();
        assertThat(some.absent()).contains("temperature 36.8", "level of consciousness A");
        assertThat(some.missing()).contains("Not written: non-blanching rash");
        assertThat(find("Bacterial meningitis", null, "Fever", "rash that does not fade").notes()).anyMatch(n -> n.contains("1.1.9"));
    }

    @Test
    void everyEmergencySaysWhatToDoAndEveryTestWhatItIsFor() {
        approveAll();
        knowledgeBase.rules().values().stream().filter(r -> r.code().startsWith("SUG-")).forEach(r -> {
            if (r.severity().equals("HIGH")) assertThat(r.parameters().path("action").asString("")).as(r.code()).isNotBlank();
        });
        List<Suggestion> tests = java.util.stream.Stream.of(ask(null, "Chest pain", "swollen leg", "coughing blood", "facial droop", "right lower quadrant pain", "right upper quadrant pain"),
                ask(null, "Sore throat", "Fever", "malaria", "joint pain", "mosquito", "flank pain", "colicky", "diarrhoea", "bloody", "dry mouth"),
                ask(null, "ankle injury", "cannot walk", "knee pain", "foot", "ear pain", "ear discharge", "eye pain", "decreased vision", "wheezing", "cough", "crackles"),
                ask(null, "head injury", "vomited twice", "deformity", "vaginal discharge", "burning when urinating", "stiff neck", "Fever", "thirst", "Kussmaul"))
                .flatMap(r -> r.suggestions().stream()).filter(s -> s.kind().equals("INVESTIGATION")).toList();
        assertThat(tests).extracting(Suggestion::label).contains("CT head", "Venous blood gas (hospital)", "Peak flow measurement");
        assertThat(tests).allSatisfy(s -> {
            assertThat(s.purpose()).as(s.label()).isNotBlank();
            assertThat(s.purposeUrl()).as(s.label()).startsWith("https://");
        });
    }

    @Test
    void aTestOfTwoProblemsIsListedOnceForBoth() {
        approveAll();
        List<Suggestion> s = ask(null, "flank pain", "Fever", "colicky", "blood in urine", "burning when urinating").suggestions();
        assertThat(s.stream().map(x -> x.kind() + x.label().toLowerCase()).toList()).doesNotHaveDuplicates();
        assertThat(s).filteredOn(x -> x.label().equals("Urinalysis")).singleElement().satisfies(u -> assertThat(u.alsoFor()).hasSizeGreaterThan(1));
    }

    @Autowired private jakarta.persistence.EntityManager em;

    private Long anotherChild() {
        em.clear();
        return patient;
    }
}
