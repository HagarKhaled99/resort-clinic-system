package com.resortclinic.backend.intake;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.resortclinic.backend.ai.TranslationService;
import com.resortclinic.backend.intake.IntakeRules.Answer;

/**
 * The patient types allergies, medicines and illnesses in their own language; the doctor reads them in the clinic's
 * language (English). The translation is saved as the answer's details and the patient's own words as "original",
 * so both are shown. Best effort: without a translator (no GEMINI_API_KEY) or when it fails, the form is still saved
 * untranslated – it is never lost because of the AI.
 */
@Component
public class IntakeTranslator {

    public static final String CLINIC_LANGUAGE = "en";
    private static final Logger log = LoggerFactory.getLogger(IntakeTranslator.class);

    private final TranslationService translation;

    public IntakeTranslator(TranslationService translation) {
        this.translation = translation;
    }

    public Map<Integer, Answer> toClinicLanguage(Map<Integer, Answer> answers, String language) {
        if (CLINIC_LANGUAGE.equals(language) || translation.provider() == null) return answers;
        List<Integer> questions = new ArrayList<>();
        List<String> texts = new ArrayList<>();
        answers.forEach((q, a) -> {
            if (a.details() != null && !a.details().isBlank()) {
                questions.add(q);
                texts.add(a.details().trim());
            }
        });
        if (texts.isEmpty()) return answers;
        List<String> translated;
        try {
            translated = translation.translateAll(texts, language, CLINIC_LANGUAGE);
        } catch (RuntimeException e) {
            log.warn("Intake answers not translated: {}", e.getMessage());
            return answers;
        }
        Map<Integer, Answer> out = new LinkedHashMap<>(answers);
        for (int i = 0; i < questions.size(); i++) {
            Answer a = answers.get(questions.get(i));
            out.put(questions.get(i), new Answer(a.answer(), translated.get(i), texts.get(i)));
        }
        return out;
    }

    /** True when the patient typed something in another language that is not translated. */
    public static boolean notTranslated(Map<Integer, Answer> answers, String language) {
        return !CLINIC_LANGUAGE.equals(language) && answers.values().stream()
                .anyMatch(a -> a.details() != null && !a.details().isBlank() && a.original() == null);
    }
}
