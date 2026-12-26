package com.resortclinic.backend.dss;

import java.util.Collection;
import java.util.List;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.resortclinic.backend.user.CurrentUserService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * The rule knowledge base and its approval (Decision support rules page).
 *   GET  /api/dss/rules                    doctor + nurse: every rule, its source and approval status
 *   GET  /api/dss/rules/{code}/history     doctor + nurse: created / changed / approved / rejected, by whom and why
 *   POST /api/dss/rules/{code}/approve     DOCTOR only: approve the version shown
 *   POST /api/dss/rules/{code}/reject      DOCTOR only (reason required)
 *   PUT  /api/dss/rules/{code}             DOCTOR only: change wording / parameters -> new version, PENDING again
 */
@RestController
public class DssRuleController {

    public record RulesView(boolean demoMode, long approved, long pending, long rejected, Collection<DssRule> rules) {
    }

    public record Decision(@NotNull Integer version, @Size(max = 1000) String comment) {
    }

    public record Change(@NotNull Integer version, @Size(max = 1000) String recommendation,
                         @Size(max = 4000) String parameters, @Size(max = 1000) String comment) {
    }

    private final DssKnowledgeBase knowledgeBase;
    private final CurrentUserService currentUser;

    public DssRuleController(DssKnowledgeBase knowledgeBase, CurrentUserService currentUser) {
        this.knowledgeBase = knowledgeBase;
        this.currentUser = currentUser;
    }

    @GetMapping("/api/dss/rules")
    @PreAuthorize("hasRole('DOCTOR')") // clinical interpretation: doctor only (instructor feedback)
    public RulesView rules() {
        Collection<DssRule> rules = knowledgeBase.rules().values();
        return new RulesView(knowledgeBase.demoEnvironment(), rules.stream().filter(DssRule::approved).count(),
                rules.stream().filter(r -> !r.approved() && !r.rejected()).count(),
                rules.stream().filter(DssRule::rejected).count(), rules);
    }

    @GetMapping("/api/dss/rules/{code}/history")
    @PreAuthorize("hasRole('DOCTOR')") // clinical interpretation: doctor only (instructor feedback)
    public List<DssKnowledgeBase.HistoryEntry> history(@PathVariable String code) {
        return knowledgeBase.history(code);
    }

    @PostMapping("/api/dss/rules/{code}/approve")
    @PreAuthorize("hasRole('DOCTOR')")
    public DssRule approve(@PathVariable String code, @Valid @RequestBody Decision d, @AuthenticationPrincipal Jwt jwt) {
        return knowledgeBase.approve(code, d.version(), currentUser.require(jwt).getId(), d.comment());
    }

    @PostMapping("/api/dss/rules/{code}/reject")
    @PreAuthorize("hasRole('DOCTOR')")
    public DssRule reject(@PathVariable String code, @Valid @RequestBody Decision d, @AuthenticationPrincipal Jwt jwt) {
        return knowledgeBase.reject(code, d.version(), currentUser.require(jwt).getId(), d.comment());
    }

    @PutMapping("/api/dss/rules/{code}")
    @PreAuthorize("hasRole('DOCTOR')")
    public DssRule change(@PathVariable String code, @Valid @RequestBody Change c, @AuthenticationPrincipal Jwt jwt) {
        return knowledgeBase.change(code, c.version(), c.recommendation(), c.parameters(), currentUser.require(jwt).getId(),
                c.comment());
    }
}
