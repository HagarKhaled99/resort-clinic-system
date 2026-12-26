package com.resortclinic.backend.dss;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Understands what the doctor wrote, with a word list and not with AI: nothing leaves the clinic and every step can be explained.
 * dss/clinical-words.json lists other ways to write a finding (medical words, everyday English, Arabic). {@link #read} turns them
 * into the words of the rules and corrects one wrong letter in a longer medical word. What was changed is returned, so the
 * screen can show it.
 * In the list "eye ~ red" means: both words with up to three words between them, none of them a denial.
 */
@Component
public class ClinicalWords {

    /** written: as in the visit; meant: the word the rules use. */
    public record Understood(String written, String meant) {
    }

    public record Reading(String text, List<Understood> understood) {
    }

    private record Alias(Pattern pattern, String meaning, boolean keepText) {
    }

    /** Grammar, not findings: not worth telling the doctor. */
    private static final Set<String> SILENT = Set.of("no", "not", ";");
    /** Ordinary words one letter away from a medical one. */
    private static final Set<String> NOT_A_TYPO = Set.of("breast", "driving", "threat", "thread", "height", "weighs", "weighed", "stoned",
            "facing", "falling", "failing", "sleeps", "vision", "visions", "headed", "warned", "sweeping", "injure");
    private static final int MIN_TYPO_LENGTH = 6;
    private static final Pattern WORD = Pattern.compile("[a-z]{" + MIN_TYPO_LENGTH + ",}");
    private static final char MARK = '\u0001';

    private final List<Alias> aliases = new ArrayList<>();
    private final Set<String> vocabulary = new LinkedHashSet<>();

    public ClinicalWords(ObjectMapper json) {
        Map<String, String> all = new LinkedHashMap<>();
        try (InputStream in = new ClassPathResource("dss/clinical-words.json").getInputStream()) {
            for (Map.Entry<String, JsonNode> e : json.readTree(in).properties()) {
                addWords(e.getKey());
                all.put(e.getKey(), e.getKey());   // already right: "coughing blood" must not become "cough blood"
                for (JsonNode alias : e.getValue()) all.put(normalise(alias.asString()), e.getKey());
            }
        } catch (IOException e) {
            throw new IllegalStateException("dss/clinical-words.json cannot be read", e);
        }
        // "eye ~ red" first (they only add a word), then the longest: "no appetite" before "no"
        all.entrySet().stream().sorted(Comparator.comparing((Map.Entry<String, String> e) -> !e.getKey().contains("~"))
                .thenComparing(e -> -e.getKey().length())).forEach(e -> {
                    addWords(e.getKey());
                    aliases.add(new Alias(pattern(e.getKey()), e.getValue(), e.getKey().contains("~")));
                });
    }

    private void addWords(String phrase) {
        Matcher m = WORD.matcher(phrase);
        while (m.find()) vocabulary.add(m.group());
    }

    private static Pattern pattern(String alias) {
        boolean arabic = alias.codePoints().anyMatch(c -> Character.UnicodeScript.of(c) == Character.UnicodeScript.ARABIC);
        StringBuilder p = new StringBuilder("(?<![\\p{L}])");
        if (arabic) p.append("(?:[وف]?(?:بال|لل|ال|ب|ل)?)");   // "and", "the", "with" are written together with the word
        String[] words = alias.split(" ");
        for (int i = 0; i < words.length; i++) {
            if (words[i].equals("~")) {
                p.append("(?:\\s+(?!(?:no|not|without|never)\\b)[\\p{L}']+){0,3}");
                continue;
            }
            if (i > 0) p.append("\\s+").append(arabic ? "(?:ال)?" : "");
            p.append(Pattern.quote(words[i]));
        }
        return Pattern.compile(p.append("(?![\\p{L}])").toString());
    }

    /** Lower case, one kind of apostrophe, and Arabic letters that people write in several ways in one form. */
    static String normalise(String s) {
        return s.toLowerCase(Locale.ROOT).replace('’', '\'').replaceAll("[\\u064B-\\u0652\\u0640\\u0001\\uE000-\\uF8FF]", "")
                .replaceAll("[أإآ]", "ا").replace('ى', 'ي').replace('ة', 'ه').replaceAll("[ \\t\\u00A0]+", " ").replace('،', ',').replace('؛', ';');
    }

    /** ruleTerms: the words of the rules – they are correct as they are and also the targets of the spelling help. */
    public Reading read(String written, Collection<String> ruleTerms) {
        Set<String> words = new LinkedHashSet<>(vocabulary);
        for (String t : ruleTerms) {
            Matcher m = WORD.matcher(t);
            while (m.find()) words.add(m.group());
        }
        Set<Understood> understood = new LinkedHashSet<>();
        String text = WORD.matcher(normalise(written)).replaceAll(m -> {
            String meant = spelled(m.group(), words);
            if (meant == null) return m.group();
            understood.add(new Understood(m.group(), meant));
            return meant;
        });
        List<String> found = new ArrayList<>();
        for (Alias a : aliases) {
            text = a.pattern().matcher(text).replaceAll(m -> {
                found.add(a.meaning());
                boolean spellingOnly = m.group().trim().equals(a.meaning()) || oneLetterOff(m.group().trim(), a.meaning());   // diarrhea, diarrhoea
                if (!SILENT.contains(a.meaning()) && !a.keepText() && !spellingOnly) understood.add(new Understood(m.group().trim(), a.meaning()));
                // a marker, so that a later entry of the list does not translate the result again
                return Matcher.quoteReplacement(MARK + String.valueOf((char) ('\uE000' + found.size() - 1)) + MARK + (a.keepText() ? " " + m.group() : ""));
            });
        }
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == MARK) continue;
            if (c >= '\uE000' && c - '\uE000' < found.size()) out.append(found.get(c - '\uE000'));
            else out.append(c);
        }
        return new Reading(out.toString(), List.copyOf(understood));
    }

    /** The one known word that differs by one letter (missing, extra, wrong or two swapped), else null. */
    private static String spelled(String word, Set<String> words) {
        if (NOT_A_TYPO.contains(word)) return null;
        String only = null;
        for (String known : words) {
            if (word.startsWith(known) || (known.startsWith(word) && known.length() > word.length() + 1)) return null;   // "fractured", "urinat"
            if (known.charAt(0) == word.charAt(0) && oneLetterOff(word, known)) {
                if (only != null) return null;   // two candidates: do not guess
                only = known;
            }
        }
        return only;
    }

    static boolean oneLetterOff(String a, String b) {
        if (Math.abs(a.length() - b.length()) > 1) return false;
        int i = 0;
        while (i < a.length() && i < b.length() && a.charAt(i) == b.charAt(i)) i++;
        String x = a.substring(i);
        String y = b.substring(i);
        if (x.isEmpty() || y.isEmpty()) return x.length() + y.length() == 1;
        if (x.length() == y.length()) {
            return x.substring(1).equals(y.substring(1)) || (x.length() > 1 && x.charAt(0) == y.charAt(1) && x.charAt(1) == y.charAt(0)
                    && x.substring(2).equals(y.substring(2)));
        }
        return x.length() > y.length() ? x.substring(1).equals(y) : y.substring(1).equals(x);
    }
}
