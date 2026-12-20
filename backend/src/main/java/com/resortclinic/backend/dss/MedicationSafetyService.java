package com.resortclinic.backend.dss;

import java.time.LocalDate;
import java.time.Period;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.resortclinic.backend.dss.DssDtos.MedicationLine;
import com.resortclinic.backend.dss.DssDtos.MedicationRequest;
import com.resortclinic.backend.dss.DssDtos.MedicationResult;
import com.resortclinic.backend.dss.DssEvaluation.DssAlert;
import com.resortclinic.backend.encounter.Encounter.PregnancyStatus;
import com.resortclinic.backend.patient.Patient;
import com.resortclinic.backend.patient.PatientService;

/**
 * Medication safety checks of a prescription (rules MED-01 … MED-14), from structured data (Flyway V24):
 * medication_ingredients (ingredients, INN synonyms, NSAID flag) and drug_label_facts (label facts, each with its quote,
 * section and label set id). A label is used only for its own route/formulation (label_match).
 *
 * Results are honest about what was checked:
 *  - CONFIRMED match: structured data (an allergy entry that IS the ingredient, age from the date of birth, two lines of
 *    this prescription, recorded gestation weeks).
 *  - POSSIBLE match: found in free text (allergies inside a longer entry, chronic diseases, current medicines).
 *  - CHECK_INCOMPLETE: allergy status unknown, pregnancy unknown, no label for the product, or rules pending approval.
 *    "No issues found" is shown only when every check could run.
 * The existing allergy warning (AllergyChecker) is kept unchanged next to these checks until they are validated.
 */
@Service
public class MedicationSafetyService {

    private static final Pattern SPLIT = Pattern.compile("[,;/\\n]|\\band\\b|\\+");

    private final DssKnowledgeBase knowledgeBase;
    private final PatientService patients;
    private final JdbcTemplate jdbc;

    public MedicationSafetyService(DssKnowledgeBase knowledgeBase, PatientService patients, JdbcTemplate jdbc) {
        this.knowledgeBase = knowledgeBase;
        this.patients = patients;
        this.jdbc = jdbc;
    }

    record Ingredient(String name, List<String> synonyms, boolean nsaid) {
        List<String> names() {
            List<String> all = new ArrayList<>(List.of(name));
            all.addAll(synonyms);
            return all;
        }
    }

    record Fact(String type, String ruleCode, String severity, List<String> terms, Integer number, String quote,
                String quoteType, String section, String setId) {
        String cited() {
            return ("PARAPHRASE".equals(quoteType) ? "(label, paraphrased) " : "(label) ") + quote
                    + (section == null ? "" : " [" + section + "]");
        }
    }

    record Product(Long id, String name, String route, String labelMatch, String labelTitle, String setId, String version,
                   String note, List<Ingredient> ingredients, List<Fact> facts) {
        boolean hasNsaid() {
            return ingredients.stream().anyMatch(Ingredient::nsaid);
        }
    }

    @Transactional(readOnly = true)
    public MedicationResult evaluate(MedicationRequest r) {
        DssEvaluation ev = knowledgeBase.evaluation();
        Patient patient = patients.get(r.patientId());
        List<Product> products = r.medicationIds().stream().map(this::product).toList();
        LocalDate today = LocalDate.now();
        int ageMonths = (int) Period.between(patient.getDateOfBirth(), today).toTotalMonths();
        int ageYears = patient.ageOn(today);
        boolean female = patient.getSex() == Patient.Sex.FEMALE;
        DssRule pregRule = ev.rule("MED-14");
        boolean childBearingAge = female && ageYears >= (pregRule == null ? 12 : pregRule.intParam("minAge", 12))
                && ageYears <= (pregRule == null ? 55 : pregRule.intParam("maxAge", 55));
        PregnancyStatus pregnancy = !female ? PregnancyStatus.NOT_APPLICABLE
                : r.pregnancyStatus() != null ? r.pregnancyStatus()
                : childBearingAge ? PregnancyStatus.UNKNOWN : PregnancyStatus.NOT_APPLICABLE;
        Integer weeks = pregnancy == PregnancyStatus.PREGNANT ? r.gestationWeeks() : null;
        String currentMeds = lower(patient.getCurrentMedicines());
        List<String> allergyEntries = patient.getAllergyStatus() == Patient.AllergyStatus.DOCUMENTED
                ? Arrays.stream(SPLIT.split(lower(patient.getAllergies()))).map(String::trim).filter(s -> !s.isEmpty()).toList()
                : List.of();

        List<MedicationLine> lines = new ArrayList<>();
        for (int i = 0; i < products.size(); i++) {
            Product p = products.get(i);
            List<DssAlert> alerts = new ArrayList<>();
            Set<String> incomplete = new LinkedHashSet<>();
            int withheldBefore = ev.withheld().size();

            // no label for this ingredient + route (MED-12)
            if ("NO_LABEL".equals(p.labelMatch())) {
                String reason = p.note() == null ? "no matching label" : p.note();
                ev.emit(alerts, "MED-12", null, DssEvaluation.fill(ev.rule("MED-12").recommendation(),
                        Map.of("medicine", p.name(), "reason", reason)), null, p.name(), null);
                incomplete.add("no label for this product (" + reason + ")");
            }

            // allergies (MED-01, MED-02, MED-13)
            boolean noContraindications = p.facts().stream().anyMatch(f -> f.type().equals("NO_CONTRAINDICATIONS"));
            switch (patient.getAllergyStatus()) {
                case UNKNOWN -> {
                    ev.emit(alerts, "MED-13", null, ev.rule("MED-13").recommendation(), null, p.name(), null);
                    incomplete.add("allergy status unknown");
                }
                case NO_KNOWN_ALLERGIES -> { /* checked: nothing to match */ }
                case DOCUMENTED -> {
                    for (String entry : allergyEntries) {
                        boolean ingredientHit = false;
                        for (Ingredient ing : p.ingredients()) {
                            String n = ing.names().stream().filter(x -> entry.equals(x) || entry.equals(x + " allergy")).findFirst()
                                    .orElse(ing.names().stream().filter(x -> containsWord(entry, x)).findFirst().orElse(null));
                            {
                                boolean exact = n != null && (entry.equals(n) || entry.equals(n + " allergy"));
                                if (n != null) {
                                    ingredientHit = true;
                                    String match = exact ? "CONFIRMED" : "POSSIBLE";
                                    if (noContraindications) {
                                        Fact none = p.facts().stream().filter(f -> f.type().equals("NO_CONTRAINDICATIONS")).findFirst().get();
                                        ev.emit(alerts, "MED-01", "INFO", "Allergy entry \"" + entry + "\" names " + ing.name()
                                                + ". " + none.cited() + " – the doctor decides.", match, p.name(), null);
                                    } else {
                                        ev.emit(alerts, "MED-01", null, DssEvaluation.fill(ev.rule("MED-01").recommendation(),
                                                Map.of("allergy", entry, "medicine", p.name(), "ingredient", ing.name()))
                                                + (p.labelMatch().equals("NO_LABEL") ? " (No label retrieved for this product: ingredient match only.)" : ""),
                                                match, p.name(), null);
                                    }
                                }
                            }
                        }
                        if (ingredientHit) continue;
                        for (Fact f : p.facts()) {
                            if (!f.type().equals("ALLERGY_CLASS")) continue;
                            String term = firstTerm(entry, f.terms());
                            if (term != null) {
                                ev.emit(alerts, f.ruleCode(), f.severity(), p.name() + ": " + f.cited()
                                        + " Possible match with the allergy \"" + entry + "\" – confirm.", "POSSIBLE", p.name(), null);
                            }
                        }
                    }
                }
            }

            // conditions and age (MED-03, MED-06)
            for (Fact f : p.facts()) {
                if (f.type().equals("CONDITION")) {
                    String term = firstTerm(lower(patient.getChronicDiseases()), f.terms());
                    if (term != null) {
                        ev.emit(alerts, f.ruleCode(), f.severity(), p.name() + ": " + f.cited() + " Recorded condition mentions \""
                                + term + "\" – possible match, confirm.", "POSSIBLE", p.name(), null);
                    }
                } else if (f.type().equals("AGE_MIN_MONTHS") && f.number() != null && ageMonths < f.number()) {
                    ev.emit(alerts, f.ruleCode(), f.severity(), p.name() + ": " + f.cited() + " Patient is " + ageText(ageMonths)
                            + ".", "CONFIRMED", p.name(), null);
                }
            }

            // pregnancy (MED-04 NSAIDs per FDA; MED-05 gel; MED-06 silver sulfadiazine; MED-14 unknown)
            boolean systemicOrTopicalNsaid = p.hasNsaid() && !"OPHTHALMIC".equals(p.route());
            boolean pregnancyFacts = p.facts().stream().anyMatch(f -> f.type().startsWith("PREGNANCY"));
            if (systemicOrTopicalNsaid || pregnancyFacts) {
                if (pregnancy == PregnancyStatus.UNKNOWN || (pregnancy == PregnancyStatus.PREGNANT && weeks == null)) {
                    String missing = pregnancy == PregnancyStatus.UNKNOWN ? "pregnancy status unknown" : "gestation weeks not recorded";
                    ev.emit(alerts, "MED-14", null, DssEvaluation.fill(ev.rule("MED-14").recommendation(),
                            Map.of("medicine", p.name(), "missing", missing)), null, p.name(), null);
                    incomplete.add(missing);
                } else if (pregnancy == PregnancyStatus.RECENTLY_PREGNANT) {
                    incomplete.add("recent pregnancy / breastfeeding is not covered by these label rules");
                } else if (pregnancy == PregnancyStatus.PREGNANT) {
                    DssRule nsaidRule = ev.rule("MED-04");
                    if (systemicOrTopicalNsaid && nsaidRule != null) {
                        int w1 = nsaidRule.intParam("weeks1", 20);
                        int w2 = nsaidRule.intParam("weeks2", 30);
                        if (weeks >= w2) {
                            ev.emit(alerts, "MED-04", "HIGH", p.name() + " at " + weeks + " weeks: FDA – avoid NSAIDs at about "
                                    + w2 + " weeks and later (premature closure of the fetal ductus arteriosus). Label: avoid use at about 30 weeks gestation and later.",
                                    "CONFIRMED", p.name(), weeks);
                        } else if (weeks >= w1) {
                            ev.emit(alerts, "MED-04", "WARNING", p.name() + " at " + weeks + " weeks: FDA – avoid NSAIDs at "
                                    + w1 + " weeks or later (fetal kidney problems, low amniotic fluid). If necessary, the lowest effective dose for the shortest duration; consider ultrasound if treatment goes beyond "
                                    + nsaidRule.intParam("ultrasoundHours", 48) + " hours.", "CONFIRMED", p.name(), weeks);
                        }
                    }
                    for (Fact f : p.facts()) {
                        if (f.type().equals("PREGNANCY_WEEKS") && f.number() != null && weeks >= f.number()) {
                            ev.emit(alerts, f.ruleCode(), f.severity(), p.name() + " at " + weeks + " weeks: " + f.cited(),
                                    "CONFIRMED", p.name(), weeks);
                        } else if (f.type().equals("PREGNANCY_TERM") && f.number() != null) {
                            boolean atTerm = weeks >= f.number();
                            ev.emit(alerts, f.ruleCode(), atTerm ? f.severity() : "INFO", p.name() + " at " + weeks + " weeks: "
                                    + f.cited() + (atTerm ? "" : " \"Approaching term\" is not defined in the label – the doctor judges."),
                                    "CONFIRMED", p.name(), weeks);
                        }
                    }
                }
            }

            // the same ingredient twice (MED-07); two NSAIDs (MED-08)
            for (int j = 0; j < products.size(); j++) {
                if (j == i) continue;
                Product other = products.get(j);
                for (Ingredient ing : p.ingredients()) {
                    if (other.ingredients().stream().anyMatch(o -> o.name().equals(ing.name()))) {
                        String quote = p.facts().stream().filter(f -> f.type().equals("DUPLICATE")).map(Fact::cited).findFirst().orElse("");
                        ev.emit(alerts, "MED-07", null, "Duplicate ingredient " + ing.name() + ": " + p.name() + " and "
                                + other.name() + " in this prescription. " + quote, "CONFIRMED", p.name(), null);
                    }
                }
                if (p.hasNsaid() && other.hasNsaid() && !"OPHTHALMIC".equals(other.route()) && !"OPHTHALMIC".equals(p.route())) {
                    ev.emit(alerts, "MED-08", null, p.name() + " + " + other.name() + ": two NSAIDs. "
                            + ev.rule("MED-08").recommendation(), "CONFIRMED", p.name(), null);
                }
            }
            if (!currentMeds.isEmpty()) {
                for (Ingredient ing : p.ingredients()) {
                    String n = ing.names().stream().filter(x -> containsWord(currentMeds, x)).findFirst().orElse(null);
                    if (n != null) {
                        ev.emit(alerts, "MED-07", null, "Current medicines mention \"" + n + "\" – " + p.name() + " contains "
                                + ing.name() + ". Possible duplicate, confirm.", "POSSIBLE", p.name(), null);
                    }
                }
            }

            // interactions named in the label (MED-08 aspirin, MED-09, MED-10)
            boolean labelInteractionHit = false;
            for (Fact f : p.facts()) {
                if (!f.type().startsWith("INTERACTION")) continue;
                String inText = firstTerm(currentMeds, f.terms());
                if (inText != null) {
                    labelInteractionHit = true;
                    ev.emit(alerts, f.ruleCode(), f.severity(), p.name() + " – current medicines mention \"" + inText + "\": "
                            + f.cited() + " Possible match, confirm.", "POSSIBLE", p.name(), null);
                }
                for (int j = 0; j < products.size(); j++) {
                    if (j == i) continue;
                    Product other = products.get(j);
                    for (Ingredient o : other.ingredients()) {
                        if (o.names().stream().anyMatch(n -> firstTerm(n, f.terms()) != null)) {
                            labelInteractionHit = true;
                            ev.emit(alerts, f.ruleCode(), f.severity(), p.name() + " + " + other.name() + ": " + f.cited(),
                                    "CONFIRMED", p.name(), null);
                        }
                    }
                }
            }
            if (p.hasNsaid() && !labelInteractionHit && firstTerm(currentMeds, List.of("aspirin", "acetylsalicylic", "nsaid",
                    "ibuprofen", "naproxen", "diclofenac")) != null
                    && p.ingredients().stream().noneMatch(ing -> containsWord(currentMeds, ing.name()))) {
                ev.emit(alerts, "MED-08", null, p.name() + " – current medicines mention an NSAID or aspirin. "
                        + ev.rule("MED-08").recommendation() + " Possible match, confirm.", "POSSIBLE", p.name(), null);
            }

            // what the DailyMed labels cannot tell (MED-11)
            for (int j = i + 1; j < products.size(); j++) {
                Product other = products.get(j);
                boolean covered = alerts.stream().anyMatch(a -> a.message().contains(other.name()));
                if (!covered) {
                    String pair = p.name() + " + " + other.name();
                    ev.emit(alerts, "MED-11", null, DssEvaluation.fill(ev.rule("MED-11").recommendation(), Map.of("pair", pair)),
                            null, p.name(), null);
                    incomplete.add("interaction with " + other.name() + " not checked");
                }
            }
            if (!currentMeds.isEmpty() && !"none".equals(currentMeds.trim())) {
                incomplete.add("current medicines are free text: only interactions named in the label were searched");
            }

            if (ev.withheld().size() > withheldBefore) incomplete.add("rules pending physician approval were not applied");
            List<DssAlert> sorted = alerts.stream().sorted(Comparator.comparingInt(DssAlert::rank).reversed()).toList();
            boolean issues = sorted.stream().anyMatch(a -> a.rank() >= 1 && !List.of("MED-13", "MED-14").contains(a.ruleCode()));
            String result = issues ? "ISSUES_FOUND" : incomplete.isEmpty() ? "CHECKED_NO_ISSUES" : "CHECK_INCOMPLETE";
            lines.add(new MedicationLine(p.id(), p.name(), p.route(), p.labelMatch(), p.labelTitle(), p.setId(), p.version(),
                    p.note(), p.ingredients().stream().map(Ingredient::name).toList(), result, sorted, List.copyOf(incomplete)));
        }
        return new MedicationResult(lines, ev.withheld(), ev.demo());
    }

    private Product product(Long id) {
        List<Product> found = jdbc.query("""
                SELECT id, name, route, label_match, label_title, label_setid, label_version, label_note
                FROM medications WHERE id = ?""", (rs, n) -> new Product(rs.getLong("id"), rs.getString("name"),
                rs.getString("route"), rs.getString("label_match"), rs.getString("label_title"), rs.getString("label_setid"),
                rs.getString("label_version"), rs.getString("label_note"), List.of(), List.of()), id);
        if (found.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Medication " + id + " not found.");
        Product p = found.get(0);
        List<Ingredient> ingredients = jdbc.query("SELECT ingredient, synonyms, nsaid FROM medication_ingredients WHERE medication_id = ? ORDER BY id",
                (rs, n) -> new Ingredient(rs.getString("ingredient").toLowerCase(Locale.ROOT), terms(rs.getString("synonyms")),
                        rs.getBoolean("nsaid")), id);
        List<Fact> facts = jdbc.query("SELECT * FROM drug_label_facts WHERE medication_id = ? ORDER BY id",
                (rs, n) -> new Fact(rs.getString("fact_type"), rs.getString("rule_code"), rs.getString("severity"),
                        terms(rs.getString("match_terms")), rs.getObject("number_value", Integer.class), rs.getString("label_quote"),
                        rs.getString("quote_type"), rs.getString("label_section"), rs.getString("setid")), id);
        // label facts only when the label fits the product (never another route)
        return new Product(p.id(), p.name(), p.route(), p.labelMatch(), p.labelTitle(), p.setId(), p.version(), p.note(),
                ingredients, "NO_LABEL".equals(p.labelMatch()) ? List.of() : facts);
    }

    private static List<String> terms(String csv) {
        if (csv == null || csv.isBlank()) return List.of();
        return Arrays.stream(csv.toLowerCase(Locale.ROOT).split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
    }

    private static String lower(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT);
    }

    /** A word (or the start of a word: "epilep" finds "epilepsy") in a text. */
    static boolean containsWord(String text, String word) {
        if (text == null || text.isEmpty() || word == null || word.isEmpty()) return false;
        return Pattern.compile("(^|[^\\p{L}])" + Pattern.quote(word)).matcher(text).find();
    }

    private static String firstTerm(String text, List<String> terms) {
        if (text == null || text.isEmpty()) return null;
        return terms.stream().filter(t -> containsWord(text, t)).findFirst().orElse(null);
    }

    private static String ageText(int months) {
        return months < 24 ? months + " months old" : (months / 12) + " years old";
    }
}
