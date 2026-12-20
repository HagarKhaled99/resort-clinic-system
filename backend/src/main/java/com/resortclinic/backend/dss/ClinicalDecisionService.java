package com.resortclinic.backend.dss;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.resortclinic.backend.dss.DssDtos.ClinicalRequest;
import com.resortclinic.backend.dss.DssDtos.ClinicalResult;
import com.resortclinic.backend.dss.DssDtos.News2View;
import com.resortclinic.backend.dss.DssDtos.RelevantHistory;
import com.resortclinic.backend.dss.DssEvaluation.DssAlert;
import com.resortclinic.backend.encounter.Encounter.PregnancyStatus;
import com.resortclinic.backend.encounter.EncounterDtos.VitalSignsDto;
import com.resortclinic.backend.patient.Patient;
import com.resortclinic.backend.patient.PatientService;

import tools.jackson.databind.JsonNode;

/**
 * Clinical decision support on the visit form (rules CDS-01 … CDS-14 of dss_rules).
 *
 *  - NEWS2 only for adults (16+) who are not pregnant and not recently pregnant (RCP rec. 2). Otherwise: no score, a note,
 *    and the raw vital signs; child and pregnancy rules (NICE NG254 / NG255) are NOT invented – they are listed as
 *    missing sources (CDS-P01 … P04).
 *  - Unknown pregnancy in a woman of 12–55: NEWS2 is still calculated, with the warning that it is not validated in
 *    pregnancy (CDS-11).
 *  - Incomplete measurements follow RCP (CDS-08/09): the score is calculated and marked incomplete; a single red
 *    parameter and an incomplete total that already reaches 5 or 7 still trigger.
 *  - Dangerous values are scored, never treated as typing errors. Only physically impossible values (CDS-10) are left
 *    out of the score – which then says it is incomplete.
 *  - Scale 2 only when the doctor selects it; COPD in the history only prompts (CDS-06).
 */
@Service
public class ClinicalDecisionService {

    private final DssKnowledgeBase knowledgeBase;
    private final PatientService patients;
    private final DssAlertLog log;

    public ClinicalDecisionService(DssKnowledgeBase knowledgeBase, PatientService patients, DssAlertLog log) {
        this.knowledgeBase = knowledgeBase;
        this.patients = patients;
        this.log = log;
    }

    @Transactional(readOnly = true)
    public ClinicalResult evaluate(ClinicalRequest r) {
        DssEvaluation ev = knowledgeBase.evaluation();
        Patient patient = patients.get(r.patientId());
        List<DssAlert> alerts = new ArrayList<>();
        LocalDate today = LocalDate.now();
        int age = patient.ageOn(today);
        boolean female = patient.getSex() == Patient.Sex.FEMALE;

        // pregnancy as used by the rules: not asked for a woman of child-bearing age = UNKNOWN
        DssRule unknownRule = ev.rule("CDS-11");
        int minAge = unknownRule == null ? 12 : unknownRule.intParam("minAge", 12);
        int maxAge = unknownRule == null ? 55 : unknownRule.intParam("maxAge", 55);
        boolean childBearingAge = female && age >= minAge && age <= maxAge;
        PregnancyStatus pregnancy = r.pregnancyStatus();
        if (!female) pregnancy = PregnancyStatus.NOT_APPLICABLE;
        else if (pregnancy == null) pregnancy = childBearingAge ? PregnancyStatus.UNKNOWN : PregnancyStatus.NOT_APPLICABLE;
        boolean pregnantNowOrRecently = pregnancy == PregnancyStatus.PREGNANT || pregnancy == PregnancyStatus.RECENTLY_PREGNANT;

        // relevant history (CDS-12) and allergy status (CDS-13)
        RelevantHistory history = new RelevantHistory(patient.getAllergyStatus().name(), patient.getAllergies(),
                patient.getChronicDiseases(), patient.getCurrentMedicines());
        if (notBlank(patient.getAllergies()) || notBlank(patient.getChronicDiseases()) || notBlank(patient.getCurrentMedicines())) {
            ev.emit(alerts, "CDS-12", null, "Relevant history: " + historyLine(patient), null, "history", null);
        }
        if (patient.getAllergyStatus() == Patient.AllergyStatus.UNKNOWN) {
            ev.emit(alerts, "CDS-13", null, ev.rule("CDS-13").recommendation(), null, "allergy status", null);
        }
        if (childBearingAge && pregnancy == PregnancyStatus.UNKNOWN) {
            ev.emit(alerts, "CDS-11", null, ev.rule("CDS-11").recommendation(), null, "pregnancy", null);
        }

        VitalSignsDto v = r.vitalSigns();
        News2.Input input = v == null ? null : new News2.Input(v.respiratoryRate(), v.spo2(), v.onOxygen(), v.systolic(),
                v.pulse(), v.consciousness(), v.temperature(), v.spo2Scale(),
                v.unobtainable() == null ? Set.of() : Set.copyOf(v.unobtainable()));
        News2View news2;
        DssRule scoring = ev.rule("CDS-01");
        JsonNode limits = ev.rule("CDS-10") == null ? null : ev.rule("CDS-10").parameters();

        if (input == null || News2.nothingRecorded(input)) {
            news2 = new News2View("NOT_RECORDED", null, null, List.of(), List.of(), "No vital signs recorded yet.");
        } else if (age < (scoring == null ? 16 : scoring.intParam("minAge", 16)) || pregnantNowOrRecently) {
            String who = age < 16 ? "the patient is under 16" : pregnancy == PregnancyStatus.PREGNANT ? "the patient is pregnant"
                    : "the patient was recently pregnant";
            ev.emit(alerts, "CDS-05", null, "NEWS2 not calculated – " + who + ". " + ev.rule("CDS-05").recommendation(), null,
                    "NEWS2", null);
            news2 = new News2View("NOT_APPLICABLE", null, null, List.of(), List.of(), "NEWS2 is not used: " + who + ".");
            impossibleValues(ev, alerts, input, limits);
        } else if (!ev.usable("CDS-01")) {
            ev.emit(alerts, "CDS-01", null, "", null, "NEWS2", null); // only records that it was withheld
            news2 = new News2View("WITHHELD", null, null, List.of(), List.of(),
                    "NEWS2 rule pending physician approval – not shown.");
            impossibleValues(ev, alerts, input, limits);
        } else {
            News2.Result s = News2.score(input, scoring.parameters(), limits);
            String completeness = s.complete() ? "complete" : "INCOMPLETE – missing " + String.join(", ", s.missing());
            ev.emit(alerts, "CDS-01", null, DssEvaluation.fill(scoring.recommendation(),
                    Map.of("total", s.total(), "complete", completeness)), null, "NEWS2", s.total());
            if (!s.complete()) {
                ev.emit(alerts, "CDS-08", null, DssEvaluation.fill(ev.rule("CDS-08").recommendation(),
                        Map.of("missing", String.join(", ", s.missing()))), null, "NEWS2 incomplete", null);
            }
            for (News2.Part p : s.unobtainable()) {
                ev.emit(alerts, "CDS-09", null, DssEvaluation.fill(ev.rule("CDS-09").recommendation(),
                        Map.of("parameter", p.label())), null, p.parameter(), null);
            }
            for (News2.Part p : s.impossible()) {
                ev.emit(alerts, "CDS-10", null, DssEvaluation.fill(ev.rule("CDS-10").recommendation(),
                        Map.of("parameter", p.label(), "value", p.value())), null, p.parameter(), null);
            }
            for (News2.Part p : s.redScores()) {
                ev.emit(alerts, "CDS-02", null, DssEvaluation.fill(ev.rule("CDS-02").recommendation(),
                        Map.of("parameter", p.label(), "value", p.value())), null, p.parameter(), 3);
            }
            DssRule high = ev.rule("CDS-04");
            DssRule medium = ev.rule("CDS-03");
            String partial = s.complete() ? "" : " The score is incomplete – the true total is at least " + s.total() + ".";
            if (high != null && s.total() >= high.intParam("min", 7)) {
                ev.emit(alerts, "CDS-04", null, high.recommendation() + partial, null, "NEWS2 aggregate", s.total());
            } else if (medium != null && s.total() >= medium.intParam("min", 5)) {
                ev.emit(alerts, "CDS-03", null, medium.recommendation() + partial, null, "NEWS2 aggregate", s.total());
            }
            if (s.scale() == 1 && matches(patient.getChronicDiseases(), ev.rule("CDS-06"))) {
                ev.emit(alerts, "CDS-06", null, ev.rule("CDS-06").recommendation(), "POSSIBLE", "SpO2 scale", null);
            }
            if (matches(patient.getChronicDiseases(), ev.rule("CDS-07"))) {
                ev.emit(alerts, "CDS-07", null, ev.rule("CDS-07").recommendation(), "POSSIBLE", "spinal cord injury", null);
            }
            String note = (s.scale() == 2 ? "SpO2 Scale 2 (selected by the doctor). " : "SpO2 Scale 1. ")
                    + "Aid to clinical judgement – RCP: thresholds for community settings have not been determined."
                    + (pregnancy == PregnancyStatus.UNKNOWN ? " Pregnancy status unknown: NEWS2 is not validated in pregnancy." : "");
            news2 = new News2View(s.complete() ? "CALCULATED" : "INCOMPLETE", s.total(), s.scale(), s.parts(), s.missing(), note);
        }

        firstAid(ev, alerts, r.complaint(), input);

        List<DssAlert> marked = log.markRepeats(patient.getId(), alerts, r.encounterId(), ev);
        List<DssAlert> sorted = marked.stream().sorted(Comparator.comparingInt(DssAlert::rank).reversed()).toList();
        return new ClinicalResult(sorted, news2, history, pregnancy.name(), ev.withheld(), ev.demo());
    }

    /**
     * CDS-P04 (IFRC First Aid Guidelines 2025): severe hyperthermia – temperature above the rule's limit (p. 446) – and
     * suspected anaphylaxis named in the complaint (p. 376). Every age; the advice text is the rule's parameter, quoted.
     */
    private static void firstAid(DssEvaluation ev, List<DssAlert> alerts, String complaint, News2.Input input) {
        DssRule rule = ev.rule("CDS-P04");
        if (rule == null || rule.parameters() == null) return;
        JsonNode p = rule.parameters();
        if (input != null && input.temperature() != null
                && input.temperature().doubleValue() > rule.doubleParam("heatTempAboveC", 40)) {
            boolean altered = input.consciousness() != null && !"A".equalsIgnoreCase(input.consciousness());
            ev.emit(alerts, "CDS-P04", altered ? "CRITICAL" : null, p.path("heatAdvice").asString()
                    + (altered ? " Altered consciousness recorded." : ""), null, "temperature", null);
        }
        if (matches(complaint, rule)) {
            ev.emit(alerts, "CDS-P04", "CRITICAL", p.path("anaphylaxisAdvice").asString(), "POSSIBLE", "anaphylaxis", null);
        }
    }

    /** Outside NEWS2 (children, pregnancy, rule withheld) an impossible value is still pointed out. */
    private static void impossibleValues(DssEvaluation ev, List<DssAlert> alerts, News2.Input input, JsonNode limits) {
        if (limits == null) return;
        DssRule rule = ev.rule("CDS-10");
        check(ev, alerts, rule, "rr", input.respiratoryRate(), limits);
        check(ev, alerts, rule, "spo2", input.spo2(), limits);
        check(ev, alerts, rule, "sbp", input.systolic(), limits);
        check(ev, alerts, rule, "pulse", input.pulse(), limits);
        if (input.temperature() != null) check(ev, alerts, rule, "temp", input.temperature().doubleValue(), limits);
    }

    private static void check(DssEvaluation ev, List<DssAlert> alerts, DssRule rule, String parameter, Number value,
                              JsonNode limits) {
        JsonNode range = limits.get(parameter);
        if (value == null || range == null) return;
        double x = value.doubleValue();
        if (x < range.get(0).asDouble() || x > range.get(1).asDouble()) {
            ev.emit(alerts, "CDS-10", null, DssEvaluation.fill(rule.recommendation(),
                    Map.of("parameter", News2.label(parameter), "value", value)), null, parameter, null);
        }
    }

    /** The rule's search words in a free text (always a POSSIBLE match). */
    static boolean matches(String text, DssRule rule) {
        if (text == null || text.isBlank() || rule == null || rule.parameters() == null) return false;
        String t = text.toLowerCase(Locale.ROOT);
        for (JsonNode term : rule.parameters().path("terms")) {
            if (t.contains(term.asString())) return true;
        }
        return false;
    }

    private static String historyLine(Patient p) {
        List<String> parts = new ArrayList<>();
        parts.add("allergies " + (p.getAllergyStatus() == Patient.AllergyStatus.NO_KNOWN_ALLERGIES ? "none known"
                : p.getAllergyStatus() == Patient.AllergyStatus.UNKNOWN ? "not recorded" : p.getAllergies()));
        if (notBlank(p.getChronicDiseases())) parts.add("conditions " + p.getChronicDiseases());
        if (notBlank(p.getCurrentMedicines())) parts.add("medicines " + p.getCurrentMedicines());
        return String.join(" · ", parts);
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }
}
