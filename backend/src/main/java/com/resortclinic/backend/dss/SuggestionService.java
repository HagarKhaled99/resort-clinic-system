package com.resortclinic.backend.dss;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;

import com.resortclinic.backend.dss.DssDtos.Suggestion;
import com.resortclinic.backend.dss.DssDtos.SuggestionRequest;
import com.resortclinic.backend.dss.DssDtos.SuggestionResult;
import com.resortclinic.backend.encounter.EncounterDtos.VitalSignsDto;
import com.resortclinic.backend.patient.Patient;
import com.resortclinic.backend.patient.PatientService;

import tools.jackson.databind.JsonNode;

/**
 * "Suspected Diagnosis & Further Investigations": what the approved rules SUG-… (Flyway V43) suggest for the visit as it is
 * now. The text is read with {@link ClinicalWords}, the record adds age, sex, chronic diseases and current medicines. A suggestion shows the findings that led to it, what is still missing, its limits and its source. Nothing is saved,
 * confirmed or ordered here – the doctor accepts, changes or rejects it.
 */
@Service
public class SuggestionService {

    private static final Pattern VALUE = Pattern.compile("@(\\w+)(>=|<=|>|<|!=)([\\w.]+)");
    private static final Map<String, String> LABELS = Map.of("temperature", "temperature", "spo2", "SpO2", "systolic",
            "systolic blood pressure", "pulse", "pulse", "respiratoryRate", "respiratory rate", "consciousness", "level of consciousness");

    private static final Pattern DENIED_AFTER = Pattern.compile("[\\p{L}]*\\s*(?:[:=]\\s*(?:no|none|absent|denied|negative)|(?:is |was )?(?:absent|denied))"
            + "\\s*(?:[.;,)]|$)");
    private static final int MAX_UNDERSTOOD = 20;

    private final DssKnowledgeBase knowledgeBase;
    private final PatientService patients;
    private final ClinicalWords words;

    public SuggestionService(DssKnowledgeBase knowledgeBase, PatientService patients, ClinicalWords words) {
        this.knowledgeBase = knowledgeBase;
        this.patients = patients;
        this.words = words;
    }

    /** What is known at this moment: the text of the visit, the recorded values and the patient's record. */
    private record Known(String text, VitalSignsDto vitals, int age, String conditions, String medicines) {
    }

    public SuggestionResult evaluate(SuggestionRequest r) {
        DssEvaluation ev = knowledgeBase.evaluation();
        Patient patient = patients.get(r.patientId());
        List<DssRule> rules = knowledgeBase.rules().values().stream()
                .filter(x -> x.parameters() != null && "SUGGESTION".equals(x.parameters().path("kind").asString("")))
                .sorted(Comparator.comparing((DssRule x) -> !urgent(x))).toList();   // emergencies first, then the order of the rules
        Set<String> ruleTerms = new LinkedHashSet<>();
        rules.forEach(x -> ruleTerms.addAll(allTerms(x.parameters())));
        ClinicalWords.Reading visit = words.read(r.findings() == null ? "" : r.findings().stream().filter(Objects::nonNull)
                .collect(Collectors.joining(" . ")), ruleTerms);
        Known known = new Known(visit.text(), r.vitalSigns(), patient.ageOn(LocalDate.now()),
                words.read(text(patient.getChronicDiseases()), ruleTerms).text(), words.read(text(patient.getCurrentMedicines()), ruleTerms).text());

        Map<String, Suggestion> out = new LinkedHashMap<>();   // the same diagnosis or test only once
        Set<String> withheld = new LinkedHashSet<>();
        for (DssRule rule : rules) {
            JsonNode p = rule.parameters();
            if (known.age() < p.path("minAge").asInt(0) || known.age() > p.path("maxAge").asInt(200)) continue;
            String sex = p.path("sex").asString("");
            if (!sex.isEmpty() && (patient.getSex() == null || !sex.equals(patient.getSex().name()))) continue;
            if (terms(p.path("none")).stream().anyMatch(t -> mentions(known.text(), t))) continue;
            List<String> findings = new ArrayList<>();
            Set<String> missing = new LinkedHashSet<>();
            boolean all = p.path("all").size() > 0;
            for (JsonNode group : p.path("all")) all &= matches(group, known, findings, missing);
            int fulfilled = 0;
            for (JsonNode group : p.path("atLeast").path("groups")) if (matches(group, known, findings, missing)) fulfilled++;
            if (!all || fulfilled < p.path("atLeast").path("min").asInt(0)) continue;
            if (!ev.usable(rule.code())) {
                if (!rule.rejected()) withheld.add(rule.code());
                continue;
            }
            matches(p.path("supports"), known, findings, new LinkedHashSet<>());   // more signs for the same problem; never needed for the rule
            missing.addAll(terms(p.path("ask")));
            List<String> context = new ArrayList<>();
            for (JsonNode c : p.path("context")) {
                if (matches(c.path(0).asString(), known, new LinkedHashSet<>()) != null) context.add(c.path(1).asString());
            }
            for (String d : terms(p.path("diagnoses"))) add(out, rule, "DIAGNOSIS", d, null, findings, missing, context);
            for (JsonNode i : p.path("investigations")) {
                add(out, rule, "INVESTIGATION", i.path(0).asString(), i.path(1).asString(), findings, missing, context);
            }
        }
        return new SuggestionResult(List.copyOf(out.values()), List.copyOf(withheld), ev.demo(),
                visit.understood().stream().limit(MAX_UNDERSTOOD).toList());
    }

    /** Rules of severity HIGH describe emergencies. */
    private static boolean urgent(DssRule rule) {
        return "HIGH".equals(rule.severity()) || "CRITICAL".equals(rule.severity());
    }

    private static void add(Map<String, Suggestion> out, DssRule rule, String kind, String label, String category, List<String> findings,
                            Set<String> missing, List<String> context) {
        Suggestion s = new Suggestion(rule.code(), rule.version(), kind, label, category, rule.title(), distinct(findings, List.of()),
                List.copyOf(missing), rule.parameters().path("limitations").asString(""), rule.sourceTitle(), rule.sourceSection(),
                rule.sourceUrl(), rule.sourceVersion(), rule.approved() ? "APPROVED" : "PENDING", urgent(rule),
                rule.parameters().path("investigations").size() == 0 && !urgent(rule), context, List.of());
        out.merge(kind + "|" + label.toLowerCase(Locale.ROOT), s, (first, again) -> new Suggestion(first.ruleCode(), first.ruleVersion(),
                kind, first.label(), first.category(), first.title(), distinct(first.findings(), again.findings()), first.missing(), first.limitations(), first.source(),
                first.sourceSection(), first.sourceUrl(), first.sourceVersion(), first.approvalStatus(), first.urgent(), first.noRoutineTests(),
                distinct(first.context(), again.context()), distinct(first.alsoFor(), List.of(again.ruleCode() + " " + again.title()))));
    }

    private static List<String> distinct(List<String> a, List<String> b) {
        Set<String> all = new LinkedHashSet<>(a);
        all.addAll(b);
        return List.copyOf(all);
    }

    private static String text(String s) {
        return s == null ? "" : s;
    }

    private static List<String> allTerms(JsonNode p) {
        List<String> all = new ArrayList<>(terms(p.path("none")));
        all.addAll(terms(p.path("supports")));
        for (JsonNode g : p.path("all")) all.addAll(terms(g));
        for (JsonNode g : p.path("atLeast").path("groups")) all.addAll(terms(g));
        return all;
    }

    private static boolean matches(JsonNode group, Known known, List<String> findings, Set<String> missing) {
        boolean any = false;
        for (String term : terms(group)) {
            String hit = matches(term, known, missing);
            if (hit == null) continue;
            any = true;
            findings.add(hit);
        }
        return any;
    }

    /** One term of a rule: the finding as text, or null. */
    private static String matches(String term, Known known, Set<String> missing) {
        if (term.startsWith("@no:")) return denied(known.text(), term.substring(4)) ? "no " + term.substring(4) : null;
        if (term.startsWith("@condition:")) return mentions(known.conditions(), term.substring(11)) ? "in the record: " + full(known.conditions(), term.substring(11)) : null;
        if (term.startsWith("@medicine:")) return mentions(known.medicines(), term.substring(10)) ? "current medicine: " + full(known.medicines(), term.substring(10)) : null;
        if (term.startsWith("@")) return value(term, known.vitals(), known.age(), missing);
        return mentions(known.text(), term) ? full(known.text(), term.trim()) : null;
    }

    /** "diarrh" -> "diarrhoea": the whole word as it stands in the text. */
    private static String full(String text, String term) {
        Matcher m = Pattern.compile("(?<![\\p{L}])" + Pattern.quote(term.toLowerCase(Locale.ROOT)) + "[\\p{L}]*").matcher(text);
        return m.find() ? m.group() : term;
    }

    private static List<String> terms(JsonNode list) {
        List<String> all = new ArrayList<>();
        for (JsonNode n : list) all.add(n.asString());
        return all;
    }

    /** The text says it, and does not deny it ("no fever", "without vomiting", "fever: no"). */
    static boolean mentions(String text, String term) {
        return occurs(text, term, false);
    }

    /** The text says that it is absent – and nowhere that it is present. Not written is not denied. */
    static boolean denied(String text, String term) {
        return occurs(text, term, true) && !mentions(text, term);
    }

    private static boolean occurs(String text, String term, boolean denied) {
        Matcher m = Pattern.compile("(^|[^\\p{L}])" + Pattern.quote(term.toLowerCase(Locale.ROOT))).matcher(text);
        while (m.find()) {
            String before = text.substring(Math.max(0, m.start() + m.group(1).length() - 40), m.start() + m.group(1).length());
            before = before.substring(Math.max(before.lastIndexOf('.'), Math.max(before.lastIndexOf(';'), before.lastIndexOf(':'))) + 1);
            boolean no = before.matches("(?s).*\\b(no|not|without|denies|denied|never|negative for)(\\s+[\\p{L}-]+(,| or)?){0,3}\\s*$")
                    || before.endsWith("non-") || DENIED_AFTER.matcher(text).region(m.end(), text.length()).lookingAt();
            if (no == denied) return true;
        }
        return false;
    }

    /** "@temperature>=38": the finding as text when the recorded value fits, else null. Not recorded = missing, never normal. */
    private static String value(String term, VitalSignsDto v, int age, Set<String> missing) {
        Matcher m = VALUE.matcher(term);
        if (!m.matches()) return null;
        String name = m.group(1);
        if (name.equals("age")) return compare(age, m.group(2), Double.parseDouble(m.group(3))) ? "age " + age : null;
        Object recorded = v == null ? null : switch (name) {
            case "temperature" -> v.temperature();
            case "spo2" -> v.spo2();
            case "systolic" -> v.systolic();
            case "pulse" -> v.pulse();
            case "respiratoryRate" -> v.respiratoryRate();
            case "consciousness" -> v.consciousness() == null || v.consciousness().isBlank() ? null : v.consciousness();
            default -> null;
        };
        if (recorded == null) {
            missing.add("Not recorded: " + LABELS.getOrDefault(name, name));
            return null;
        }
        boolean fits = recorded instanceof Number n ? compare(n.doubleValue(), m.group(2), Double.parseDouble(m.group(3)))
                : m.group(2).equals("!=") && !m.group(3).equalsIgnoreCase(recorded.toString());
        return fits ? LABELS.getOrDefault(name, name) + " " + recorded : null;
    }

    private static boolean compare(double a, String op, double b) {
        return switch (op) {
            case ">=" -> a >= b;
            case "<=" -> a <= b;
            case ">" -> a > b;
            case "<" -> a < b;
            default -> a != b;
        };
    }
}
