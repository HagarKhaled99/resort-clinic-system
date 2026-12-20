package com.resortclinic.backend.chat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Health questions of the guests (owner: Hagar).
 *   GET  /api/health-chat         is the chat set up? + the trusted sources (for the "Sources" note in the portal)
 *   POST /api/health-chat         {"question": "...", "language": "de", "history": [{"role": "user"|"assistant", "text": "..."}]}
 *                                 -> {status, answer, urgency, sources}
 * Guests only (the PATIENT role). The Gemini key stays on the server. Nothing is stored. To protect the free AI quota,
 * one login may ask HEALTH_CHAT_LIMIT questions (default 15) per 10 minutes.
 */
@RestController
@RequestMapping("/api/health-chat")
public class HealthChatController {

    public record Question(@NotBlank(message = "Please type your question.")
                           @Size(max = 500, message = "Please keep the question short (500 characters at most).") String question,
                           String language,
                           @Size(max = 8) List<@Valid HistoryTurn> history) {
    }

    public record HistoryTurn(String role, @Size(max = 3000) String text) {
    }

    private static final Duration WINDOW = Duration.ofMinutes(10);

    private final HealthChatService chat;
    private final HealthKnowledgeBase kb;
    private final int limit;
    private final Map<String, Deque<Instant>> asked = new ConcurrentHashMap<>();
    Clock clock = Clock.systemUTC();

    public HealthChatController(HealthChatService chat, HealthKnowledgeBase kb,
                                @Value("${HEALTH_CHAT_LIMIT:15}") int limit) {
        this.chat = chat;
        this.kb = kb;
        this.limit = limit;
    }

    @GetMapping
    @PreAuthorize("hasRole('PATIENT')")
    public Map<String, Object> status() {
        return Map.of("ready", chat.isReady(), "sources", kb.sources().values());
    }

    @PostMapping
    @PreAuthorize("hasRole('PATIENT')")
    public HealthChatService.Answer ask(@Valid @RequestBody Question q, @AuthenticationPrincipal Jwt jwt) {
        countQuestion(jwt.getSubject());
        List<HealthChatService.Turn> history = q.history() == null ? List.of()
                : q.history().stream().filter(t -> t != null)
                        .map(t -> new HealthChatService.Turn(t.role(), t.text())).toList();
        return chat.ask(q.question().strip(), q.language(), history);
    }

    private void countQuestion(String login) {
        Instant now = clock.instant();
        Deque<Instant> times = asked.computeIfAbsent(login, k -> new ArrayDeque<>());
        synchronized (times) {
            while (!times.isEmpty() && times.peekFirst().isBefore(now.minus(WINDOW))) times.pollFirst();
            if (times.size() >= limit) {
                throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                        "You asked many questions in a short time. Please wait a few minutes – or book an appointment with the clinic doctor.");
            }
            times.addLast(now);
        }
    }
}
