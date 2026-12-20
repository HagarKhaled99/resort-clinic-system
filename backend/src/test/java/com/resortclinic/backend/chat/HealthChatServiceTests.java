package com.resortclinic.backend.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.resortclinic.backend.ai.GeminiClient;

import tools.jackson.databind.json.JsonMapper;

/** The chatbot's rules with a tiny knowledge base and Gemini faked (no key, no quota used). */
class HealthChatServiceTests {

    private static final float[] BURNS = {1, 0, 0};
    private static final float[] SUN = {0.8f, 0.6f, 0};
    private static final float[] OTHER = {0, 0, 1};

    private GeminiClient gemini;
    private HealthChatService chat;

    @BeforeEach
    void tinyKnowledgeBase() {
        HealthKnowledgeBase kb = new HealthKnowledgeBase(List.of(
                new HealthKnowledgeBase.Chunk("ifrc-1", "ifrc", "Burns", "First aid steps", "https://ifrc.example/#page=288", 288,
                        "1. Cool the burn with clean running water for at least 10 minutes.", BURNS),
                new HealthKnowledgeBase.Chunk("medlineplus-2", "medlineplus", "Sun Exposure", "Summary",
                        "https://medlineplus.gov/sunexposure.html", null, "Use sunscreen with an SPF of 15 or higher.", SUN),
                new HealthKnowledgeBase.Chunk("ifrc-3", "ifrc", "Hiccups", "Key action", "https://ifrc.example/#page=441", 441,
                        "Hiccups usually stop by themselves.", OTHER)),
                Map.of("ifrc", new HealthKnowledgeBase.SourceInfo("IFRC guidelines", "IFRC", "https://ifrc.example", "non-commercial"),
                       "medlineplus", new HealthKnowledgeBase.SourceInfo("MedlinePlus", "U.S. National Library of Medicine (NIH)",
                               "https://medlineplus.gov/", "public domain")),
                "test-embedding", 3);
        gemini = mock(GeminiClient.class);
        when(gemini.isConfigured()).thenReturn(true);
        chat = new HealthChatService(kb, gemini, JsonMapper.builder().build(), 0.60);
    }

    @Test
    void answersOnlyFromTheClosestExcerptsAndCitesTheOnesItUsed() {
        when(gemini.embedQuery(anyString(), eq("test-embedding"), eq(3))).thenReturn(BURNS);
        when(gemini.generateQuickJson(anyString())).thenReturn("""
                {"status":"answered","answer":"- Kühlen Sie die Verbrennung 10 Minuten mit Wasser.","used":[2,1],"urgency":"none"}""");

        HealthChatService.Answer a = chat.ask("Wie behandle ich einen Sonnenbrand?", "de", List.of());

        assertThat(a.status()).isEqualTo("answered");
        assertThat(a.answer()).startsWith("- Kühlen");
        assertThat(a.sources()).extracting(HealthChatService.Source::title)
                .containsExactly("MedlinePlus – Sun Exposure", "IFRC First Aid Guidelines 2025 – Burns");
        assertThat(a.sources().get(1).url()).isEqualTo("https://ifrc.example/#page=288");
        ArgumentCaptor<String> prompt = ArgumentCaptor.forClass(String.class);
        verify(gemini).generateQuickJson(prompt.capture());
        assertThat(prompt.getValue()).contains("Cool the burn", "SPF of 15", "German", "Use ONLY the numbered EXCERPTS")
                .doesNotContain("Hiccups"); // too far from the question: not sent to the model
    }

    @Test
    void nothingCloseEnoughIsNotFoundAndTheModelIsNotAsked() {
        // best score 0.55 (Hiccups) – below the 0.60 needed
        when(gemini.embedQuery(anyString(), anyString(), anyInt())).thenReturn(new float[] {0.5f, -0.6f, 0.55f});

        HealthChatService.Answer a = chat.ask("What is the capital of France?", "en", List.of());

        assertThat(a.status()).isEqualTo("not_found");
        assertThat(a.answer()).isNull();
        assertThat(a.sources()).isEmpty();
        verify(gemini, never()).generateQuickJson(anyString());
    }

    @Test
    void theModelCanSayTheSourcesDoNotAnswerIt() {
        when(gemini.embedQuery(anyString(), anyString(), anyInt())).thenReturn(BURNS);
        when(gemini.generateQuickJson(anyString())).thenReturn("{\"status\":\"not_found\",\"answer\":\"\",\"used\":[],\"urgency\":\"none\"}");

        assertThat(chat.ask("Do burns need a tetanus vaccine?", "en", List.of()).status()).isEqualTo("not_found");
    }

    @Test
    void medicinesAndDosesAreForTheDoctor() {
        when(gemini.embedQuery(anyString(), anyString(), anyInt())).thenReturn(BURNS);
        when(gemini.generateQuickJson(anyString())).thenReturn("{\"status\":\"needs_doctor\",\"answer\":\"\",\"used\":[],\"urgency\":\"none\"}");

        HealthChatService.Answer a = chat.ask("Which antibiotic cream should I put on my burn?", "en", List.of());

        assertThat(a.status()).isEqualTo("needs_doctor");
        assertThat(a.urgency()).isEqualTo("clinic"); // the portal offers the booking
        assertThat(a.answer()).isNull();
    }

    @Test
    void warningSignsAlwaysShowTheEmergencyButtonInEveryLanguage() {
        when(gemini.embedQuery(anyString(), anyString(), anyInt())).thenReturn(BURNS);
        when(gemini.generateQuickJson(anyString())).thenReturn("{\"status\":\"answered\",\"answer\":\"…\",\"used\":[1],\"urgency\":\"none\"}");

        assertThat(chat.ask("My husband has chest pain after the burn", "en", List.of()).urgency()).isEqualTo("emergency");
        assertThat(chat.ask("زوجي لديه ألم في الصدر", "ar", List.of()).urgency()).isEqualTo("emergency");
        assertThat(chat.ask("Мой сын НЕ ДЫШИТ", "ru", List.of()).urgency()).isEqualTo("emergency");
        assertThat(chat.ask("Mój ojciec jest nieprzytomny", "pl", List.of()).urgency()).isEqualTo("emergency");
        assertThat(chat.ask("I have a small burn on my finger", "en", List.of()).urgency()).isEqualTo("none");
    }

    @Test
    void aSourceTheModelMadeUpIsReplacedByTheClosestExcerpt() {
        when(gemini.embedQuery(anyString(), anyString(), anyInt())).thenReturn(BURNS);
        when(gemini.generateQuickJson(anyString())).thenReturn("{\"status\":\"answered\",\"answer\":\"Cool it.\",\"used\":[7,\"x\"],\"urgency\":\"maybe\"}");

        HealthChatService.Answer a = chat.ask("I burned my hand on the grill", "en", List.of());

        assertThat(a.sources()).extracting(HealthChatService.Source::title).containsExactly("IFRC First Aid Guidelines 2025 – Burns");
        assertThat(a.urgency()).isEqualTo("none"); // an unknown urgency is ignored
    }

    @Test
    void aShortFollowUpIsSearchedTogetherWithTheQuestionBeforeIt() {
        when(gemini.embedQuery(anyString(), anyString(), anyInt())).thenReturn(BURNS);
        when(gemini.generateQuickJson(anyString())).thenReturn("{\"status\":\"answered\",\"answer\":\"Yes.\",\"used\":[1],\"urgency\":\"none\"}");

        chat.ask("And for a child?", "en", List.of(new HealthChatService.Turn("user", "How do I cool a burn?"),
                new HealthChatService.Turn("assistant", "Cool it with running water.")));

        verify(gemini).embedQuery(eq("How do I cool a burn?\nAnd for a child?"), anyString(), anyInt());
    }

    @Test
    void anUnknownLanguageIsAnsweredInEnglish() {
        when(gemini.embedQuery(anyString(), anyString(), anyInt())).thenReturn(BURNS);
        when(gemini.generateQuickJson(anyString())).thenReturn("{\"status\":\"answered\",\"answer\":\"Cool it.\",\"used\":[1],\"urgency\":\"none\"}");

        chat.ask("burn", "xx", List.of());

        ArgumentCaptor<String> prompt = ArgumentCaptor.forClass(String.class);
        verify(gemini).generateQuickJson(prompt.capture());
        assertThat(prompt.getValue()).contains("Write in English");
    }

    @Test
    void theAnswerComesAsASummaryNumberedStepsAndWarningSigns() {
        when(gemini.embedQuery(anyString(), anyString(), anyInt())).thenReturn(BURNS);
        when(gemini.generateQuickJson(anyString())).thenReturn("""
                {"status":"answered","summary":"Cool the burn quickly.",
                 "steps":["1. Hold it under cool running water for 20 minutes.","- Remove rings near the burn.","  ","Cover it loosely."],
                 "warnings":["The burn is larger than your hand.","It is on the face."],"used":[1],"urgency":"clinic"}""");

        HealthChatService.Answer a = chat.ask("I burned my hand", "en", List.of());

        assertThat(a.summary()).isEqualTo("Cool the burn quickly.");
        assertThat(a.steps()).containsExactly("Hold it under cool running water for 20 minutes.", "Remove rings near the burn.",
                "Cover it loosely.");
        assertThat(a.warnings()).hasSize(2);
        assertThat(a.answer()).isEqualTo("""
                Cool the burn quickly.
                1. Hold it under cool running water for 20 minutes.
                2. Remove rings near the burn.
                3. Cover it loosely.
                ! The burn is larger than your hand.
                ! It is on the face.""");
    }
}
