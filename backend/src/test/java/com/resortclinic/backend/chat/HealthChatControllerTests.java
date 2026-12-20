package com.resortclinic.backend.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.resortclinic.backend.support.TestTokens;
import com.resortclinic.backend.user.Role;

/** The guest health chat endpoint: who may ask, the checks, the question limit and the real knowledge base file. */
@SpringBootTest(properties = "HEALTH_CHAT_LIMIT=3")
@AutoConfigureMockMvc
@Import(TestTokens.class)
class HealthChatControllerTests {

    @Autowired private MockMvc mockMvc;
    @Autowired private TestTokens tokens;
    @Autowired private HealthKnowledgeBase kb;
    @MockitoBean private HealthChatService chat;

    private ResultActions ask(String token, String body) throws Exception {
        return mockMvc.perform(post("/api/health-chat").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private String guest(String login) {
        return tokens.bearer(login, "Guest " + login, Role.PATIENT);
    }

    @Test
    void aGuestGetsTheAnswerWithItsSources() throws Exception {
        when(chat.ask(eq("How do I treat sunburn?"), eq("en"), anyList())).thenReturn(new HealthChatService.Answer(
                "answered", "1. Cool the skin.", "", List.of("Cool the skin."), List.of(), "none",
                List.of(new HealthChatService.Source("MedlinePlus – Sun Exposure", "U.S. National Library of Medicine (NIH)",
                        "Summary", "https://medlineplus.gov/sunexposure.html"))));

        ask(guest("sr-301"), "{\"question\":\"  How do I treat sunburn? \",\"language\":\"en\",\"history\":[]}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("answered"))
                .andExpect(jsonPath("$.steps[0]").value("Cool the skin."))
                .andExpect(jsonPath("$.sources[0].url").value("https://medlineplus.gov/sunexposure.html"));
    }

    @Test
    void onlyGuestsUseTheChat() throws Exception {
        ask(tokens.nurse(), "{\"question\":\"Sunburn?\",\"language\":\"en\"}").andExpect(status().isForbidden());
        ask(tokens.hotel(), "{\"question\":\"Sunburn?\",\"language\":\"en\"}").andExpect(status().isForbidden());
        mockMvc.perform(post("/api/health-chat").contentType(MediaType.APPLICATION_JSON).content("{\"question\":\"Sunburn?\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void anEmptyOrVeryLongQuestionIsRefused() throws Exception {
        ask(guest("sr-302"), "{\"question\":\"   \",\"language\":\"en\"}").andExpect(status().isBadRequest());
        ask(guest("sr-302"), "{\"question\":\"" + "a".repeat(501) + "\",\"language\":\"en\"}").andExpect(status().isBadRequest());
    }

    @Test
    void oneLoginMayAskOnlyAFewQuestionsInTenMinutes() throws Exception {
        when(chat.ask(anyString(), anyString(), anyList()))
                .thenReturn(new HealthChatService.Answer("not_found", null, null, List.of(), List.of(), "none", List.of()));
        for (int i = 0; i < 3; i++) {
            ask(guest("sr-303"), "{\"question\":\"Question " + i + "\",\"language\":\"de\"}").andExpect(status().isOk());
        }
        ask(guest("sr-303"), "{\"question\":\"One more\",\"language\":\"de\"}")
                .andExpect(status().isTooManyRequests())
                .andExpect(status().reason(org.hamcrest.Matchers.containsString("many questions")));
        ask(guest("sr-304"), "{\"question\":\"Another room\",\"language\":\"de\"}").andExpect(status().isOk());
    }

    @Test
    void theStatusListsTheTrustedSources() throws Exception {
        when(chat.isReady()).thenReturn(true);
        mockMvc.perform(get("/api/health-chat").header("Authorization", guest("sr-305")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ready").value(true))
                .andExpect(jsonPath("$.sources[*].publisher", org.hamcrest.Matchers.hasItems(
                        "International Federation of Red Cross and Red Crescent Societies (IFRC)",
                        "U.S. National Library of Medicine (NIH)")));
    }

    @Test
    void theRealKnowledgeBaseIsBuiltIntoTheServer() {
        assertThat(kb.isReady()).isTrue();
        assertThat(kb.size()).isGreaterThan(400);
        assertThat(kb.embeddingModel()).isEqualTo("gemini-embedding-001");
        assertThat(kb.sources()).containsKeys("ifrc", "medlineplus");
        assertThat(kb.sources().get("ifrc").licence()).contains("non-commercial");
    }
}
