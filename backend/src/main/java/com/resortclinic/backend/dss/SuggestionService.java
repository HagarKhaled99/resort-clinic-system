package com.resortclinic.backend.dss;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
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

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import com.resortclinic.backend.dss.DssDtos.Suggestion;
import com.resortclinic.backend.dss.DssDtos.SuggestionRequest;
import com.resortclinic.backend.dss.DssDtos.SuggestionResult;
import com.resortclinic.backend.encounter.EncounterDtos.VitalSignsDto;
import com.resortclinic.backend.patient.Patient;
import com.resortclinic.backend.patient.PatientService;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * "Suspected Diagnosis & Further Investigations": what the approved rules SUG-… (Flyway V43) suggest for the visit as it is
 * now. The text is read with {@link ClinicalWords}, the record adds age, sex, chronic diseases and current medicines. A suggestion shows the findings that led to it, what is still missing, its limits and its source. Nothing is saved,
 * confirmed or ordered here – the doctor accepts, changes or rejects it.
 */
@Service
public class SuggestionService {

    private static final Pattern VALUE = Pattern.compile("@(\\w+)(>=|<=|>|<|!=)([\\w.]+)");
    private static final Map<String, String> LABELS = Map.ofEntries(Map.entry("spo2", "SpO2"), Map.entry("systolic", "systolic blood pressure"),
            Map.entry("respiratoryRate", "respiratory rate"), Map.entry("consciousness", "level of consciousness"),
            Map.entry("labGlucose", "blood sugar"), Map.entry("labKetones", "ketones"), Map.entry("labUrineKetones", "ketones"),
            Map.entry("labPh", "blood pH"), Map.entry("labBicarbonate", "bicarbonate"));
    private static final Map<String, String> UNITS = Map.of("labGlucose", " mg/dL", "labKetones", " mmol/L", "labUrineKetones", "+", "labBicarbonate", " mmol/L");

    // Laboratory values as written in the visit. A blood pH must say "blood", "venous" …: a urine pH means something else.
    private static final String IS = "(?:[\\s:=(]|is|was|of|level|result|now)*";
    private static final Pattern GLUCOSE = Pattern.compile("(?<!urine )(?:glucose|blood sugar|rbs|bgl)" + IS + "(\\d{1,4}(?:\\.\\d+)?)(?![\\d.]*\\s*\\+)\\s*(mg|mmol)?");
    private static final Pattern KETONES = Pattern.compile("(?:ketones?|hydroxybutyrate|bhb)" + IS + "(\\d{1,2}(?:\\.\\d+)?)\\s*mmol");
    private static final Pattern URINE_KETONES = Pattern.compile("ketones?" + IS + "(?:([1-4])\\s*\\+|(\\+{1,4}))");
    private static final Pattern PH = Pattern.compile("(?:venous|arterial|blood|vbg|abg)(?: gas)?[\\s:]*ph" + IS + "([67]\\.\\d{1,2})");
    private static final Pattern BICARBONATE = Pattern.compile("(?:bicarbonate|hco3)" + IS + "(\\d{1,2}(?:\\.\\d+)?)");
    private static final double MG_PER_MMOL_GLUCOSE = 18.016;

    private static final Pattern DENIED_AFTER = Pattern.compile("[\\p{L}]*\\s*(?:[:=]\\s*(?:no|none|absent|denied|negative)|(?:is |was )?(?:absent|denied))"
            + "\\s*(?:[.;,)]|$)");
    private static final int MAX_UNDERSTOOD = 20;

    private final DssKnowledgeBase knowledgeBase;
    private final PatientService patients;
    private final ClinicalWords words;
    /** term of a rule (a value without its limit) -> the finding it stands for; dss/finding-groups.json. */
    private final Map<String, String> groupOf = new HashMap<>();
    /** test -> { what it is for, source }; dss/test-purposes.json. */
    private final JsonNode purposes;

    public SuggestionService(DssKnowledgeBase knowledgeBase, PatientService patients, ClinicalWords words, ObjectMapper json) {
        read(json, "dss/finding-groups.json").properties().forEach(g -> terms(g.getValue()).forEach(t -> groupOf.put(t, g.getKey())));
        this.purposes = read(json, "dss/test-purposes.json");
        this.knowledgeBase = knowledgeBase;
        this.patients = patients;
        this.words = words;
    }

    private static JsonNode read(ObjectMapper json, String file) {
        try (InputStream in = new ClassPathResource(file).getInputStream()) {
            return json.readTree(in);
        } catch (IOException e) {
            throw new IllegalStateException(file + " cannot be read", e);
        }
    }

    /** What is known at this moment: the text of the visit, the recorded and written values and the patient's record. */
    private record Known(String text, VitalSignsDto vitals, Map<String, Double> labs, int age, String conditions, String medicines) {
    }

    /**
     * The findings of one suggestion, sorted by what they stand for: "fever" and "temperature 39.2" are one present finding.
     * other = a recorded value outside the rule's limit.
     */
    private static final class Evidence {
        private final Map<String, Set<String>> present = new LinkedHashMap<>();
        private final Map<String, String> other = new LinkedHashMap<>();
        private final Set<String> denied = new LinkedHashSet<>();
        private final Set<String> notRecorded = new LinkedHashSet<>();
        private final Set<String> notMeasured = new LinkedHashSet<>();   // the findings those values belong to
        private final Set<String> notMentioned = new LinkedHashSet<>();
        private final Set<String> asks = new LinkedHashSet<>();

        void add(Evidence more) {
            more.present.forEach((group, hits) -> present.computeIfAbsent(group, g -> new LinkedHashSet<>()).addAll(hits));
            more.other.forEach(other::putIfAbsent);
            denied.addAll(more.denied);
            notRecorded.addAll(more.notRecorded);
            notMeasured.addAll(more.notMeasured);
            notMentioned.addAll(more.notMentioned);
            asks.addAll(more.asks);
        }

        List<String> findings() {
            List<String> all = new ArrayList<>();
            present.forEach((group, hits) -> {
                // "pain" beside "flank pain" is the same word of the text, not another finding
                if (hits.size() == 1 && present.entrySet().stream().filter(e -> !e.getKey().equals(group)).flatMap(e -> e.getValue().stream())
                        .anyMatch(x -> !hits.contains(x) && (" " + x + " ").contains(" " + hits.iterator().next() + " "))) return;
                List<String> more = new ArrayList<>(hits);
                String first = more.remove(0);
                if (other.containsKey(group)) more.add("recorded: " + other.get(group));
                all.add(more.isEmpty() ? first : first + " (" + String.join(", ", more) + ")");
            });
            return all;
        }

        List<String> absent() {
            Set<String> all = new LinkedHashSet<>();
            denied.stream().filter(g -> !present.containsKey(g)).forEach(g -> all.add("no " + g));
            other.forEach((group, value) -> {
                if (!present.containsKey(group)) all.add(value);
            });
            return List.copyOf(all);
        }

        List<String> missing() {
            Set<String> all = new LinkedHashSet<>(notRecorded);
            notMentioned.stream().filter(g -> !present.containsKey(g) && !denied.contains(g) && !other.containsKey(g) && !notMeasured.contains(g))
                    .forEach(g -> all.add("Not written: " + g));
            all.addAll(asks);
            return List.copyOf(all);
        }
    }

    private record Draft(DssRule rule, boolean urgent, JsonNode diagnoses, JsonNode tests, String action, List<String> notes,
                         List<String> context, Evidence evidence) {
    }

    public SuggestionResult evaluate(SuggestionRequest r) {
        DssEvaluation ev = knowledgeBase.evaluation();
        Patient patient = patients.get(r.patientId());
        List<DssRule> rules = knowledgeBase.rules().values().stream()
                .filter(x -> x.parameters() != null && "SUGGESTION".equals(x.parameters().path("kind").asString("")))
                .toList();
        Set<String> ruleTerms = new LinkedHashSet<>();
        rules.forEach(x -> {
            ruleTerms.addAll(terms(x.parameters().path("none")));
            ruleTerms.addAll(allTerms(x.parameters()));
        });
        ClinicalWords.Reading visit = words.read(r.findings() == null ? "" : r.findings().stream().filter(Objects::nonNull)
                .collect(Collectors.joining(" . ")), ruleTerms);
        Known known = new Known(visit.text(), r.vitalSigns(), labs(visit.text()), patient.ageOn(LocalDate.now()),
                words.read(text(patient.getChronicDiseases()), ruleTerms).text(), words.read(text(patient.getCurrentMedicines()), ruleTerms).text());

        List<Draft> drafts = new ArrayList<>();
        Set<String> withheld = new LinkedHashSet<>();
        for (DssRule rule : rules) {
            JsonNode p = rule.parameters();
            if (known.age() < p.path("minAge").asInt(0) || known.age() > p.path("maxAge").asInt(200)) continue;
            String sex = p.path("sex").asString("");
            if (!sex.isEmpty() && (patient.getSex() == null || !sex.equals(patient.getSex().name()))) continue;
            if (terms(p.path("none")).stream().anyMatch(t -> mentions(known.text(), t))) continue;
            if (!fits(p.path("all"), known)) continue;
            long fulfilled = p.path("atLeast").path("groups").valueStream().filter(g -> fitsOne(g, known)).count();
            if (p.path("all").isEmpty() || fulfilled < p.path("atLeast").path("min").asInt(0)) continue;
            if (!ev.usable(rule.code())) {
                if (!rule.rejected()) withheld.add(rule.code());
                continue;
            }
            List<String> notes = p.path("levels").valueStream().filter(l -> fits(l.path("all"), known) && !fitsOne(l.path("none"), known))
                    .map(l -> l.path("note").asString("")).toList();
            JsonNode emergency = p.path("emergency");
            boolean raised = !notes.isEmpty() && !emergency.isMissingNode();
            Evidence evidence = new Evidence();
            allTerms(p).forEach(t -> look(t, known, evidence));
            evidence.asks.addAll(terms(p.path("ask")));
            List<String> context = new ArrayList<>();
            for (JsonNode c : p.path("context")) {
                if (hit(c.path(0).asString(), known) != null) context.add(c.path(1).asString());
            }
            JsonNode from = raised ? emergency : p;
            drafts.add(new Draft(rule, raised || urgent(rule), from.path("diagnoses"), from.path("investigations"), from.path("action").asString(""),
                    notes, context, evidence));
        }
        drafts.sort(Comparator.comparing((Draft d) -> !d.urgent()));   // a rule can become an emergency through its levels

        Map<String, Suggestion> out = new LinkedHashMap<>();   // the same diagnosis or test only once
        Map<String, Evidence> evidence = new HashMap<>();
        for (Draft d : drafts) {
            for (String diagnosis : terms(d.diagnoses())) add(out, evidence, d, "DIAGNOSIS", diagnosis, null);
            for (JsonNode i : d.tests()) add(out, evidence, d, "INVESTIGATION", i.path(0).asString(), i.path(1).asString());
        }
        return new SuggestionResult(List.copyOf(out.values()), List.copyOf(withheld), ev.demo(),
                visit.understood().stream().limit(MAX_UNDERSTOOD).toList());
    }

    /** Rules of severity HIGH describe emergencies. */
    private static boolean urgent(DssRule rule) {
        return "HIGH".equals(rule.severity()) || "CRITICAL".equals(rule.severity());
    }

    private void add(Map<String, Suggestion> out, Map<String, Evidence> evidence, Draft d, String kind, String label, String category) {
        String key = kind + "|" + label.toLowerCase(Locale.ROOT);
        Evidence e = evidence.computeIfAbsent(key, k -> new Evidence());
        e.add(d.evidence());
        DssRule rule = d.rule();
        JsonNode purpose = purposes.path(label);
        out.merge(key, new Suggestion(rule.code(), rule.version(), kind, label, category, rule.title(), e.findings(), e.missing(),
                rule.parameters().path("limitations").asString(""), rule.sourceTitle(), rule.sourceSection(), rule.sourceUrl(),
                rule.sourceVersion(), rule.approved() ? "APPROVED" : "PENDING", d.urgent(), d.tests().isEmpty() && !d.urgent(), d.context(),
                List.of(), e.absent(), d.action(), d.notes(), purpose.path(0).asString(null), purpose.path(1).asString(null)),
                (first, again) -> new Suggestion(first.ruleCode(), first.ruleVersion(), kind, first.label(), first.category(), first.title(),
                        again.findings(), again.missing(), first.limitations(), first.source(), first.sourceSection(), first.sourceUrl(),
                        first.sourceVersion(), first.approvalStatus(), first.urgent(), first.noRoutineTests(),
                        distinct(first.context(), again.context()), distinct(first.alsoFor(), List.of(again.ruleCode() + " " + again.title())),
                        again.absent(), first.action(), distinct(first.notes(), again.notes()), first.purpose(), first.purposeUrl()));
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
        Set<String> all = new LinkedHashSet<>();
        for (JsonNode g : p.path("all")) all.addAll(terms(g));
        for (JsonNode g : p.path("atLeast").path("groups")) all.addAll(terms(g));
        all.addAll(terms(p.path("supports")));
        for (JsonNode level : p.path("levels")) for (JsonNode g : level.path("all")) all.addAll(terms(g));
        return List.copyOf(all);
    }

    /** One term of every group. */
    private static boolean fits(JsonNode groups, Known known) {
        return groups.valueStream().allMatch(g -> fitsOne(g, known));
    }

    private static boolean fitsOne(JsonNode group, Known known) {
        return terms(group).stream().anyMatch(t -> hit(t, known) != null);
    }

    /** Sorts one term of a rule into present, absent or unknown. */
    private void look(String term, Known known, Evidence e) {
        Matcher m = VALUE.matcher(term);
        boolean value = m.matches();
        String key = value ? "@" + m.group(1) : term;
        String group = groupOf.getOrDefault(key, key);
        String hit = hit(term, known);
        if (hit != null) {
            e.present.computeIfAbsent(group, g -> new LinkedHashSet<>()).add(hit);
            e.other.remove(group);
        } else if (value) {
            String name = m.group(1);
            if (name.equals("age")) return;
            Object recorded = recorded(name, known);
            if (recorded != null) {
                if (e.present.getOrDefault(group, Set.of()).stream().noneMatch(x -> x.startsWith(label(name)))) e.other.put(group, text(name, recorded));
            } else if (!(label(name).equals("ketones") && (known.labs().containsKey("labKetones") || known.labs().containsKey("labUrineKetones")))) {
                e.notMeasured.add(group);
                e.notRecorded.add("Not recorded: " + label(name) + (known.labs().containsKey(name + "?") ? " with its unit (mg/dL or mmol/L)" : ""));
            }
        } else if (groupOf.containsKey(term)) {   // only findings with a name for the screen
            String place = term.startsWith("@condition:") ? known.conditions() : known.text();
            if (denied(place, term.startsWith("@") ? term.substring(term.indexOf(':') + 1) : term)) e.denied.add(group);
            else e.notMentioned.add(group);
        }
    }

    /** One term of a rule: the finding as text, or null. */
    private static String hit(String term, Known known) {
        if (term.startsWith("@no:")) return denied(known.text(), term.substring(4)) ? "no " + term.substring(4) : null;
        if (term.startsWith("@condition:")) return mentions(known.conditions(), term.substring(11)) ? "in the record: " + full(known.conditions(), term.substring(11)) : null;
        if (term.startsWith("@medicine:")) return mentions(known.medicines(), term.substring(10)) ? "current medicine: " + full(known.medicines(), term.substring(10)) : null;
        if (term.startsWith("@")) return value(term, known);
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

    /** "@temperature>=38": the finding as text when the recorded value fits, else null. Not recorded never fits. */
    private static String value(String term, Known known) {
        Matcher m = VALUE.matcher(term);
        if (!m.matches()) return null;
        String name = m.group(1);
        Object recorded = name.equals("age") ? (Object) known.age() : recorded(name, known);
        if (recorded == null) return null;
        boolean fits = recorded instanceof Number n ? compare(n.doubleValue(), m.group(2), Double.parseDouble(m.group(3)))
                : m.group(2).equals("!=") && !m.group(3).equalsIgnoreCase(recorded.toString());
        return fits ? text(name, recorded) : null;
    }

    private static Object recorded(String name, Known known) {
        if (name.startsWith("lab")) return known.labs().get(name);
        VitalSignsDto v = known.vitals();
        return v == null ? null : switch (name) {
            case "temperature" -> v.temperature();
            case "spo2" -> v.spo2();
            case "systolic" -> v.systolic();
            case "pulse" -> v.pulse();
            case "respiratoryRate" -> v.respiratoryRate();
            case "consciousness" -> v.consciousness() == null || v.consciousness().isBlank() ? null : v.consciousness();
            default -> null;
        };
    }

    private static String label(String name) {
        return LABELS.getOrDefault(name, name);
    }

    private static String text(String name, Object recorded) {
        String number = name.startsWith("lab") ? new BigDecimal(recorded.toString()).stripTrailingZeros().toPlainString() : recorded.toString();
        return label(name) + " " + number + UNITS.getOrDefault(name, "");
    }

    /** Laboratory values the doctor wrote. "labGlucose?" = a blood sugar without a unit: it is asked for, never guessed. */
    static Map<String, Double> labs(String text) {
        Map<String, Double> labs = new HashMap<>();
        Matcher m = GLUCOSE.matcher(text);
        while (m.find()) {
            double v = Double.parseDouble(m.group(1));
            if (m.group(2) == null) labs.put("labGlucose?", v);
            else labs.put("labGlucose", m.group(2).equals("mg") ? v : Math.round(v * MG_PER_MMOL_GLUCOSE));
        }
        m = KETONES.matcher(text);
        while (m.find()) labs.put("labKetones", Double.parseDouble(m.group(1)));
        m = URINE_KETONES.matcher(text);
        while (m.find()) labs.put("labUrineKetones", m.group(1) != null ? Double.parseDouble(m.group(1)) : m.group(2).length());
        m = PH.matcher(text);
        while (m.find()) labs.put("labPh", Double.parseDouble(m.group(1)));
        m = BICARBONATE.matcher(text);
        while (m.find()) labs.put("labBicarbonate", Double.parseDouble(m.group(1)));
        return labs;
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
