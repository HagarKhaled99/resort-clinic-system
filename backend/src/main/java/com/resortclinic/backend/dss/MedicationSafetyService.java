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
import org.springframework.web.server.ResponseStatusException;

import com.resortclinic.backend.dss.DssDtos.MedicationLine;
import com.resortclinic.backend.dss.DssDtos.MedicationRequest;
import com.resortclinic.backend.dss.DssDtos.MedicationResult;
import com.resortclinic.backend.dss.DssEvaluation.DssAlert;
import com.resortclinic.backend.dss.DssDtos.Identification;
import com.resortclinic.backend.dss.DssDtos.MedicineInput;
import com.resortclinic.backend.encounter.AllergyChecker;
import com.resortclinic.backend.encounter.Encounter.PregnancyStatus;
import com.resortclinic.backend.medication.DrugCatalogService;
import com.resortclinic.backend.medication.DrugLabelService;
import com.resortclinic.backend.medication.DrugLabelService.LabelText;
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
 * Medicines outside the stock are identified through the catalogue (RxNav) or the active ingredient the doctor typed; what
 * cannot be identified is CHECK_INCOMPLETE, never "no issues".
 * For them the U.S. product label (openFDA, {@link DrugLabelService}) is searched for the other medicines, diseases, allergies and
 * pregnancy (MED-15, MED-16). That is a word search: a hit shows the sentence, no hit never means "safe".
 * The allergy warning ({@link #ALLERGY}) needs no rule approval: it extends the warning the clinic always had
 * (AllergyChecker) to every medicine and compares the documented allergy with the ingredients and their ATC class.
 */
@Service
public class MedicationSafetyService {

    private static final Pattern SPLIT = Pattern.compile("[,;/\\n]|\\band\\b|\\+");

    private final DssKnowledgeBase knowledgeBase;
    private final PatientService patients;
    private final JdbcTemplate jdbc;
    private final DrugCatalogService catalog;
    private final DrugLabelService labels;

    public static final String ALLERGY = "ALLERGY";

    public MedicationSafetyService(DssKnowledgeBase knowledgeBase, PatientService patients, JdbcTemplate jdbc,
                                   DrugCatalogService catalog, DrugLabelService labels) {
        this.knowledgeBase = knowledgeBase;
        this.patients = patients;
        this.jdbc = jdbc;
        this.catalog = catalog;
        this.labels = labels;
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
                   String note, List<Ingredient> ingredients, List<Fact> facts,
                   Identification identification, List<String> atc, List<String> gaps, List<LabelText> labelTexts) {
        boolean hasNsaid() {
            return ingredients.stream().anyMatch(Ingredient::nsaid);
        }
    }

    public MedicationResult evaluate(MedicationRequest r) {
        DssEvaluation ev = knowledgeBase.evaluation();
        Patient patient = patients.get(r.patientId());
        List<MedicineInput> inputs = r.all();
        List<Product> products = inputs.stream().map(this::product).toList();
        Map<String, List<String>> knownNames = catalog.knownNames();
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
            Set<String> incomplete = new LinkedHashSet<>(p.gaps());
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

            if (patient.getAllergyStatus() == Patient.AllergyStatus.DOCUMENTED) {
                allergyWarning(alerts, incomplete, p, allergyEntries, patient.getAllergies(), knownNames);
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

            labelSearch(ev, alerts, p, i, products, patient, allergyEntries, currentMeds, knownNames, pregnancy);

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
                    p.note(), p.ingredients().stream().map(Ingredient::name).toList(), result, sorted, List.copyOf(incomplete),
                    inputs.get(i).key(), p.identification(), incomplete.isEmpty() ? null : DssDtos.SAFETY_INCOMPLETE));
        }
        return new MedicationResult(lines, ev.withheld(), ev.demo());
    }

    /** Medicines outside the stock: what their openFDA label says about the rest of the prescription and about this patient. */
    private static void labelSearch(DssEvaluation ev, List<DssAlert> alerts, Product p, int index, List<Product> products, Patient patient,
                                    List<String> allergyEntries, String currentMeds, Map<String, List<String>> knownNames, PregnancyStatus pregnancy) {
        for (int j = 0; j < products.size(); j++) {
            if (j == index) continue;
            Product other = products.get(j);
            // both labels: it is enough that one of them names the other medicine
            if (!labelNames(ev, alerts, p, p, medicineWords(other), p.name() + " + " + other.name())) {
                labelNames(ev, alerts, p, other, medicineWords(p), p.name() + " + " + other.name());
            }
        }
        if (p.labelTexts().isEmpty()) return;
        for (String entry : SPLIT.split(currentMeds)) {
            if (entry.isBlank()) continue;
            Set<String> words = new LinkedHashSet<>(LabelSearch.freeWords(entry));
            knownNames.forEach((name, atc) -> {
                if (containsWord(entry, name)) words.addAll(LabelSearch.medicineWords(List.of(name), atc));
            });
            p.ingredients().forEach(i -> words.removeAll(i.names()));   // the same medicine is MED-07
            labelNames(ev, alerts, p, p, List.copyOf(words), p.name() + " – current medicine \"" + entry.trim() + "\"");
        }
        for (String entry : SPLIT.split(lower(patient.getChronicDiseases()))) {
            contraindication(ev, alerts, p, LabelSearch.freeWords(entry), "Recorded condition \"" + entry.trim() + "\"");
        }
        for (String entry : allergyEntries) {
            contraindication(ev, alerts, p, LabelSearch.freeWords(entry), "Documented allergy \"" + entry + "\"");
        }
        if (pregnancy == PregnancyStatus.PREGNANT) contraindication(ev, alerts, p, List.of("pregnan"), "The patient is pregnant");
    }

    private static List<String> medicineWords(Product p) {
        return LabelSearch.medicineWords(p.ingredients().stream().flatMap(i -> i.names().stream()).toList(), p.atc());
    }

    private static boolean labelNames(DssEvaluation ev, List<DssAlert> alerts, Product subject, Product labelled, List<String> words, String what) {
        for (LabelText label : labelled.labelTexts()) {
            LabelSearch.Hit hit = LabelSearch.find(label, words, true);
            if (hit == null) continue;
            ev.emit(alerts, "MED-15", hit.saysNotImportant() ? "INFO" : hit.contraindication() ? "HIGH" : "WARNING", what + ": " + quoted(label, hit),
                    "POSSIBLE", subject.name(), null);
            return true;
        }
        return false;
    }

    private static void contraindication(DssEvaluation ev, List<DssAlert> alerts, Product p, List<String> words, String what) {
        for (LabelText label : p.labelTexts()) {
            LabelSearch.Hit hit = LabelSearch.find(label, words, false);
            if (hit == null) continue;
            ev.emit(alerts, "MED-16", hit.saysNotImportant() ? "INFO" : null, p.name() + ": " + what + " – " + quoted(label, hit), "POSSIBLE", p.name(), null);
            return;
        }
    }

    private static String quoted(LabelText label, LabelSearch.Hit hit) {
        return "the U.S. label of " + label.title() + ", " + label.date() + ", says: \"" + hit.sentence() + "\" [" + hit.section()
                + "]. Found by the word \"" + hit.word() + "\" – read it and decide.";
    }

    /**
     * Always on: the documented allergy against the ingredients, their ATC class and – when the medicine is unknown – its
     * name. Left out when MED-01 / MED-02 already warned about this medicine (no double cards for one finding).
     */
    private static void allergyWarning(List<DssAlert> alerts, Set<String> incomplete, Product p, List<String> entries,
                                       String allergies, Map<String, List<String>> knownNames) {
        if (alerts.stream().anyMatch(a -> List.of("MED-01", "MED-02").contains(a.ruleCode()) && a.rank() >= 1)) return;
        String message = null;
        String match = "POSSIBLE";
        for (String entry : entries) {
            Ingredient same = p.ingredients().stream().filter(i -> i.names().stream().anyMatch(n -> containsWord(entry, n))).findFirst().orElse(null);
            if (same != null) {
                message = "Documented allergy \"" + entry + "\": " + p.name() + " contains " + same.name() + ".";
                match = "CONFIRMED";
                break;
            }
            AllergyClasses.Group group = AllergyClasses.match(entry, p.atc(), knownNames);
            if (group != null && message == null) {
                message = "Documented allergy \"" + entry + "\": " + p.name() + " belongs to the " + group.label()
                        + (p.ingredients().isEmpty() ? "" : " (" + String.join(", ", p.ingredients().stream().map(Ingredient::name).toList()) + ")") + ".";
            }
        }
        if (message == null) message = AllergyChecker.check(allergies, p.name());
        if (message != null) {
            alerts.add(new DssAlert(ALLERGY, 1, "CRITICAL", "Allergy conflict", message
                    + " Choose another medicine, or acknowledge and give the reason.", match, p.name(), null, "O", false,
                    "The patient's documented allergies; ingredients and WHO ATC classes from RxNav (RxNorm)", null,
                    "https://rxnav.nlm.nih.gov", false, null));
        } else if (p.atc().isEmpty() && !p.ingredients().isEmpty()
                && p.facts().stream().noneMatch(f -> f.type().equals("ALLERGY_CLASS"))) {
            incomplete.add("no medicine class known: related allergies could not be compared");
        }
    }

    private Product product(MedicineInput input) {
        return input.medicationId() != null ? stockProduct(input.medicationId()) : externalProduct(input);
    }

    /** A medicine outside the stock: identified by its catalogue id, its name, or the ingredient the doctor typed. */
    private Product externalProduct(MedicineInput input) {
        String name = input.name() == null ? "" : input.name().trim();
        if (name.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter the name of the medicine.");
        String typed = input.activeIngredient() == null ? "" : input.activeIngredient().trim();
        List<String> gaps = new ArrayList<>();

        Found byName = null;
        if (input.rxcui() != null && !input.rxcui().isBlank()) {
            // the id must belong to the name: a changed name is looked up again
            Found byId = found(catalog.lookupId(input.rxcui()));
            if (byId.complete() && sameMedicine(byId, name)) byName = byId;
        }
        if (byName == null) byName = identify(name);

        Found used = byName;
        String status = "CATALOG";
        if (!byName.complete()) {
            Found byIngredient = typed.isEmpty() ? null : identify(typed);
            if (byIngredient != null && !byIngredient.ingredients().isEmpty()) {
                used = byName.plus(byIngredient);
                status = "DOCTOR_ENTERED";
                gaps.add("the name was not found in the catalogue; checked with the active ingredient entered by the doctor");
                if (!byIngredient.complete()) gaps.add("not every active ingredient was identified");
            } else {
                boolean unavailable = byName.unavailable() || (byIngredient != null && byIngredient.unavailable());
                status = unavailable ? "UNAVAILABLE" : "NOT_IDENTIFIED";
                gaps.add(unavailable ? "the medicine catalogue does not answer" : byName.ingredients().isEmpty()
                        ? "medicine not identified – enter its active ingredient" : "not every ingredient of the combination was identified");
            }
        } else if (!typed.isEmpty()) {
            Found byIngredient = identify(typed);
            boolean same = byIngredient.complete() && java.util.Set.copyOf(byIngredient.names()).equals(java.util.Set.copyOf(byName.names()));
            if (!same) {
                gaps.add("the active ingredient entered does not match the catalogue (" + String.join(", ", byName.names()) + ")");
                used = byName.plus(byIngredient);
            }
        }
        List<Ingredient> ingredients = used.ingredients();
        String source = status.equals("CATALOG") ? used.source() : status.equals("DOCTOR_ENTERED") ? "active ingredient entered by the doctor" : null;
        String route = input.route() == null || input.route().isBlank() ? null : input.route().trim().toUpperCase(Locale.ROOT);
        List<LabelText> found = ingredients.stream().map(i -> labels.lookup(i.name(), route)).toList();
        List<LabelText> texts = found.stream().filter(l -> l.status() == DrugLabelService.Status.FOUND).toList();
        if (!texts.isEmpty()) {
            gaps.add(texts.size() == ingredients.size() ? "the product label (openFDA) was only searched for words – a problem written in other words is not found"
                    : "a product label was found for only " + texts.size() + " of " + ingredients.size() + " active ingredients");
        }
        String note = found.stream().anyMatch(l -> l.status() == DrugLabelService.Status.UNAVAILABLE)
                ? "medicine outside the clinic's stock; the label service does not answer" : "medicine outside the clinic's stock";
        LabelText first = texts.isEmpty() ? null : texts.get(0);
        return new Product(null, name, route, first == null ? "NO_LABEL" : "LABEL_TEXT", first == null ? null : String.join(" + ", texts.stream().map(LabelText::title).toList()),
                first == null ? null : first.setId(), first == null ? null : first.date(), note, ingredients,
                List.of(), new Identification(status, source, used.classNames()), List.copyOf(used.classes().keySet()), gaps, texts);
    }

    /** What is known of a written medicine name. complete: every part of it was recognised. */
    private record Found(List<Ingredient> ingredients, Map<String, String> classes, boolean complete, boolean unavailable,
                         String source, String catalogName) {
        List<String> names() {
            return ingredients.stream().map(Ingredient::name).toList();
        }

        List<String> classNames() {
            return classes.entrySet().stream().map(e -> e.getKey() + " " + e.getValue()).toList();
        }

        Found plus(Found o) {
            Map<String, Ingredient> all = new java.util.LinkedHashMap<>();
            ingredients.forEach(i -> all.put(i.name(), i));
            o.ingredients.forEach(i -> all.putIfAbsent(i.name(), i));
            Map<String, String> codes = new java.util.TreeMap<>(classes);
            codes.putAll(o.classes);
            return new Found(List.copyOf(all.values()), codes, complete && o.complete, unavailable || o.unavailable,
                    source == null ? o.source : source, catalogName);
        }
    }

    private static final Found NOTHING = new Found(List.of(), Map.of(), true, false, null, null);

    private static boolean sameMedicine(Found byId, String name) {
        String typed = DrugCatalogService.key(name);
        String known = DrugCatalogService.key(byId.catalogName());
        return known.equals(typed) || (typed.length() >= 3 && known.contains(typed))
                || byId.names().stream().allMatch(n -> containsWord(name.toLowerCase(Locale.ROOT), n));
    }

    private Found identify(String text) {
        Found whole = identifyOne(text);
        if (whole.complete()) return whole;
        String[] parts = DrugCatalogService.key(text).split("[/+]|,| and | with ");
        if (parts.length < 2) return whole;
        Found all = NOTHING;
        for (String part : parts) all = all.plus(identifyOne(part));
        return all;
    }

    private Found identifyOne(String text) {
        String key = DrugCatalogService.key(text);
        // an ingredient of the clinic's own stock, also under its other names (paracetamol = acetaminophen)
        for (Ingredient own : stockIngredients()) {
            if (own.names().contains(key)) {
                DrugCatalogService.Entry e = catalog.lookup(own.name());
                return new Found(List.of(own), e.classes(), true, false, "clinic stock list / " + (e.source() == null ? "" : e.source()), own.name());
            }
        }
        return found(catalog.lookup(key));
    }

    private Found found(DrugCatalogService.Entry e) {
        if (e.status() != DrugCatalogService.Status.FOUND) {
            return new Found(List.of(), Map.of(), false, e.status() == DrugCatalogService.Status.UNAVAILABLE, null, null);
        }
        List<Ingredient> own = stockIngredients();
        List<Ingredient> ingredients = e.ingredients().stream().map(name -> own.stream().filter(o -> o.names().contains(name)).findFirst()
                .orElseGet(() -> new Ingredient(name, List.of(), isNsaid(e, name)))).toList();
        return new Found(ingredients, e.classes(), true, false, e.source(), e.name());
    }

    private boolean isNsaid(DrugCatalogService.Entry e, String ingredient) {
        Map<String, String> classes = e.ingredients().size() == 1 ? e.classes() : catalog.lookup(ingredient).classes();
        return classes.keySet().stream().anyMatch(c -> c.startsWith("M01A") || c.startsWith("N02BA"));
    }

    private List<Ingredient> stockIngredients() {
        return jdbc.query("SELECT DISTINCT ingredient, synonyms, nsaid FROM medication_ingredients",
                (rs, n) -> new Ingredient(rs.getString(1).toLowerCase(Locale.ROOT), terms(rs.getString(2)), rs.getBoolean(3)));
    }

    private Product stockProduct(Long id) {
        List<Product> found = jdbc.query("""
                SELECT id, name, route, label_match, label_title, label_setid, label_version, label_note
                FROM medications WHERE id = ?""", (rs, n) -> new Product(rs.getLong("id"), rs.getString("name"),
                rs.getString("route"), rs.getString("label_match"), rs.getString("label_title"), rs.getString("label_setid"),
                rs.getString("label_version"), rs.getString("label_note"), List.of(), List.of(), null, List.of(), List.of(), List.of()), id);
        if (found.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Medication " + id + " not found.");
        Product p = found.get(0);
        List<Ingredient> ingredients = jdbc.query("SELECT ingredient, synonyms, nsaid FROM medication_ingredients WHERE medication_id = ? ORDER BY id",
                (rs, n) -> new Ingredient(rs.getString("ingredient").toLowerCase(Locale.ROOT), terms(rs.getString("synonyms")),
                        rs.getBoolean("nsaid")), id);
        List<Fact> facts = jdbc.query("SELECT * FROM drug_label_facts WHERE medication_id = ? ORDER BY id",
                (rs, n) -> new Fact(rs.getString("fact_type"), rs.getString("rule_code"), rs.getString("severity"),
                        terms(rs.getString("match_terms")), rs.getObject("number_value", Integer.class), rs.getString("label_quote"),
                        rs.getString("quote_type"), rs.getString("label_section"), rs.getString("setid")), id);
        Map<String, String> classes = new java.util.TreeMap<>();
        ingredients.forEach(ing -> classes.putAll(catalog.lookup(ing.name()).classes()));
        // label facts only when the label fits the product (never another route)
        return new Product(p.id(), p.name(), p.route(), p.labelMatch(), p.labelTitle(), p.setId(), p.version(), p.note(),
                ingredients, "NO_LABEL".equals(p.labelMatch()) ? List.of() : facts,
                new Identification(ingredients.isEmpty() ? "NOT_IDENTIFIED" : "INVENTORY", "clinic stock list",
                        classes.entrySet().stream().map(e -> e.getKey() + " " + e.getValue()).toList()), List.copyOf(classes.keySet()),
                ingredients.isEmpty() ? List.of("the active ingredient of this stock medicine is not recorded") : List.of(), List.of());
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
