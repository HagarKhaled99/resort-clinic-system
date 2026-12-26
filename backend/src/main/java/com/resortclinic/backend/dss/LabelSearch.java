package com.resortclinic.backend.dss;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.resortclinic.backend.medication.DrugLabelService.LabelText;

/**
 * Looks for a medicine, a disease or an allergy in the text of a product label and returns the sentence that names it.
 * It only finds words: the sentence is always shown, so the doctor sees what the label really says.
 */
final class LabelSearch {

    record Hit(String section, String word, String sentence, boolean contraindication, boolean saysNotImportant) {
    }

    /** ATC code -> how a label names this group. */
    private static final Map<String, List<String>> GROUP_NAMES = new LinkedHashMap<>();
    static {
        GROUP_NAMES.put("M01A", List.of("nsaid", "nonsteroidal anti-inflammatory", "non-steroidal anti-inflammatory"));
        GROUP_NAMES.put("N02BA", List.of("salicylate", "nsaid"));
        for (String code : List.of("B01AA", "B01AB", "B01AE", "B01AF")) GROUP_NAMES.put(code, List.of("anticoagulant"));
        GROUP_NAMES.put("B01AC", List.of("antiplatelet"));
        GROUP_NAMES.put("N06AB", List.of("ssri", "selective serotonin", "serotonergic"));
        GROUP_NAMES.put("N06AF", List.of("maoi", "monoamine oxidase"));
        GROUP_NAMES.put("N06AG", List.of("maoi", "monoamine oxidase"));
        GROUP_NAMES.put("N06AA", List.of("tricyclic"));
        GROUP_NAMES.put("C09A", List.of("ace inhibitor", "angiotensin converting enzyme", "angiotensin-converting enzyme"));
        GROUP_NAMES.put("C09C", List.of("angiotensin receptor", "angiotensin ii"));
        GROUP_NAMES.put("C03", List.of("diuretic"));
        GROUP_NAMES.put("C07", List.of("beta-blocker", "beta blocker", "beta-adrenergic block"));
        GROUP_NAMES.put("C08", List.of("calcium channel", "calcium antagonist"));
        GROUP_NAMES.put("C01DA", List.of("nitrate", "nitric oxide donor"));
        GROUP_NAMES.put("C10AA", List.of("statin", "hmg-coa"));
        GROUP_NAMES.put("N05BA", List.of("benzodiazepine"));
        GROUP_NAMES.put("N05CD", List.of("benzodiazepine"));
        GROUP_NAMES.put("N02A", List.of("opioid"));
        GROUP_NAMES.put("J01FA", List.of("macrolide"));
        GROUP_NAMES.put("J01MA", List.of("quinolone", "fluoroquinolone"));
        GROUP_NAMES.put("J01C", List.of("penicillin"));
        GROUP_NAMES.put("H02AB", List.of("corticosteroid"));
        GROUP_NAMES.put("A02A", List.of("antacid"));
        GROUP_NAMES.put("G03A", List.of("oral contraceptive", "hormonal contraceptive"));
    }
    private static final Map<String, List<String>> LABEL_WORDS = Map.of("kidney", List.of("renal", "kidney"), "liver", List.of("hepatic", "liver"),
            "high blood pressure", List.of("hypertension"), "heart failure", List.of("heart failure"), "heart attack", List.of("myocardial infarction"));
    /** Too general to search a label for. */
    private static final Set<String> COMMON = Set.of("disease", "chronic", "history", "heart", "type", "mild", "severe", "blood", "pressure",
            "high", "syndrome", "disorder", "failure", "kidney", "liver", "attack", "since", "years", "treated", "controlled", "allergy", "allergic",
            "reaction", "after", "tablets", "tablet", "capsule", "capsules", "daily", "twice", "every", "morning", "evening", "night", "medicine",
            "medicines", "drugs", "tests", "problem", "problems", "patient", "takes", "taking", "sometimes", "unknown", "other", "insufficiency",
            "acute", "cream", "drops", "syrup", "injection");
    private static final Pattern NOT_IMPORTANT = Pattern.compile("\\b(no|not)\\s+(\\w+\\s+)?(significant|important|relevant|meaningful)", Pattern.CASE_INSENSITIVE);
    private static final int MAX_SENTENCE = 320;

    private LabelSearch() {
    }

    /** The words for a medicine: its names, and its groups as a label writes them. */
    static List<String> medicineWords(Collection<String> names, Collection<String> atcCodes) {
        Set<String> words = new LinkedHashSet<>();
        names.stream().map(n -> n.toLowerCase(Locale.ROOT).trim()).filter(n -> n.length() >= 4).forEach(words::add);
        GROUP_NAMES.forEach((code, group) -> {
            if (atcCodes.stream().anyMatch(c -> c.startsWith(code))) words.addAll(group);
        });
        return List.copyOf(words);
    }

    /** The words for something written freely ("type 2 diabetes", "kidney disease"). */
    static List<String> freeWords(String entry) {
        String e = entry.toLowerCase(Locale.ROOT).trim();
        Set<String> words = new LinkedHashSet<>();
        LABEL_WORDS.forEach((written, inLabel) -> {
            if (e.contains(written)) words.addAll(inLabel);
        });
        Arrays.stream(e.split("[^\\p{L}-]+")).filter(w -> w.length() >= 5 && !COMMON.contains(w)).forEach(words::add);
        return List.copyOf(words);
    }

    /** The most serious place first: contraindications, boxed warning, interactions. null = the words are not in the label. */
    static Hit find(LabelText label, List<String> words, boolean withInteractions) {
        Hit hit = find("Contraindications", label.contraindications(), words, true);
        if (hit == null) hit = find("Boxed warning", label.boxedWarning(), words, true);
        if (hit == null && withInteractions) hit = find("Drug interactions", label.interactions(), words, false);
        return hit;
    }

    private static Hit find(String section, String text, List<String> words, boolean contraindication) {
        Hit weak = null;
        for (String sentence : sentences(text)) {
            String lower = sentence.toLowerCase(Locale.ROOT);
            for (String word : words) {
                if (!MedicationSafetyService.containsWord(lower, word)) continue;
                boolean notImportant = NOT_IMPORTANT.matcher(sentence).find();
                Hit hit = new Hit(section, word, shorten(sentence, lower.indexOf(word)), contraindication, notImportant);
                if (!notImportant) return hit;
                if (weak == null) weak = hit;
            }
        }
        return weak;
    }

    private static List<String> sentences(String text) {
        List<String> all = new ArrayList<>();
        // a full stop ends a sentence, except inside "e.g.", "i.e." and "7.1"
        for (String s : text.split("(?<=[^.]{3}[.;])\\s+(?=[A-Z(•])|•")) if (!s.isBlank()) all.add(s.trim());
        return all;
    }

    private static String shorten(String s, int at) {
        if (s.length() <= MAX_SENTENCE) return s;
        int from = Math.max(0, Math.min(at - MAX_SENTENCE / 2, s.length() - MAX_SENTENCE));
        int to = Math.min(s.length(), from + MAX_SENTENCE);
        Matcher space = Pattern.compile("\\s").matcher(s);
        if (from > 0 && space.find(from)) from = space.end();
        int lastSpace = s.lastIndexOf(' ', to);
        if (to < s.length() && lastSpace > from) to = lastSpace;
        return (from > 0 ? "… " : "") + s.substring(from, to) + (to < s.length() ? " …" : "");
    }
}
