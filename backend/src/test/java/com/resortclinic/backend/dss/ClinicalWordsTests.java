package com.resortclinic.backend.dss;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.resortclinic.backend.dss.ClinicalWords.Understood;

import tools.jackson.databind.json.JsonMapper;

/** Reading the doctor's own words: synonyms, Arabic, one wrong letter – and never turning a denial into a finding. */
class ClinicalWordsTests {

    private final ClinicalWords words = new ClinicalWords(JsonMapper.builder().build());

    private String read(String text) {
        return words.read(text, List.of("fever", "burning when urinating")).text();
    }

    private boolean says(String text, String term) {
        return SuggestionService.mentions(read(text), term);
    }

    @Test
    void otherWordsForTheSameFinding() {
        assertThat(says("Haematuria and dysuria", "blood in urine")).isTrue();
        assertThat(says("Haematuria and dysuria", "burning when urinating")).isTrue();
        assertThat(says("The left eye is very red and painful", "red eye")).isTrue();
        assertThat(says("The left eye is very red and painful", "pain")).isTrue();
        assertThat(says("can’t walk", "unable to walk")).isTrue();
    }

    @Test
    void arabicWithItsAttachedWords() {
        assertThat(says("صداع وحمى", "headache")).isTrue();
        assertThat(says("صداع وحمى", "fever")).isTrue();
        assertThat(says("ضيق في التنفس", "shortness of breath")).isTrue();
        assertThat(says("مش قادر يمشي", "unable to walk")).isTrue();
        assertThat(says("مفيش شهية", "loss of appetite")).isTrue();
    }

    @Test
    void aDenialStaysADenial() {
        assertThat(says("no haematuria", "blood in urine")).isFalse();
        assertThat(says("مفيش حرارة", "fever")).isFalse();
        assertThat(says("بدون حرارة أو كحة", "cough")).isFalse();
        assertThat(says("مفيش حرارة وعنده كحة", "cough")).isTrue();
        assertThat(says("درجة الحرارة طبيعية", "fever")).isFalse();
        assertThat(says("the eye is not red", "red eye")).isFalse();
        assertThat(says("afebrile", "fever")).isFalse();
        assertThat(says("Fever: no. Cough: yes", "fever")).isFalse();
        assertThat(says("Soft, non-tender", "tender")).isFalse();
        assertThat(says("no fever but cough for 3 days", "cough")).isTrue();
    }

    @Test
    void oneWrongLetterIsCorrectedAndReportedOrdinaryWordsAreNot() {
        assertThat(words.read("hedache and diziness", List.of()).understood())
                .contains(new Understood("hedache", "headache"));
        assertThat(says("hedache", "headache")).isTrue();
        assertThat(says("shortnes of breath", "shortness of breath")).isTrue();
        assertThat(read("pain in the left breast while driving")).contains("breast", "driving");
        assertThat(read("fit and well, on holiday with friends")).isEqualTo("fit and well, on holiday with friends");
    }

    @Test
    void oneLetterOff() {
        assertThat(ClinicalWords.oneLetterOff("vomitting", "vomiting")).isTrue();
        assertThat(ClinicalWords.oneLetterOff("nasuea", "nausea")).isTrue();
        assertThat(ClinicalWords.oneLetterOff("hypotension", "hypertension")).isFalse();
        assertThat(ClinicalWords.oneLetterOff("fracture", "fracture")).isFalse();
    }
}
