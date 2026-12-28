package com.resortclinic.backend.encounter;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.resortclinic.backend.user.CurrentUserService;

/**
 * Values the doctor typed under "Other", kept per field so they can be chosen again (Flyway V40).
 *   GET  /api/clinical-options   doctor: {"CHEST": ["Rhonchi"], …}
 *   POST /api/clinical-options   doctor: {category, label} -> the stored label (the existing one when it was there already)
 *   DELETE /api/clinical-options?category=CHEST&label=Rhonchi   doctor: off the list; saved visits keep their own text
 * Medical wording only: text that looks like a person's data is refused. A stored option is a word in a list – never a rule
 * of the decision support.
 */
@RestController
public class ClinicalOptionController {

    private static final Set<String> CATEGORIES = Set.of("MAIN_COMPLAINT", "CHEST", "HEART", "ABDOMEN", "NEUROLOGY", "FINDING",
            "DIAGNOSIS", "TREATMENT", "INSTRUCTION", "DISPOSITION", "LAB_BLOOD", "LAB_URINE", "LAB_OTHER", "XRAY", "ULTRASOUND",
            "CT", "MRI", "OTHER");
    private static final Pattern PERSONAL = Pattern.compile("@|\\d[\\d\\s()+./-]{5,}\\d|\\b\\d{1,2}[./-]\\d{1,2}[./-]\\d{2,4}\\b|"
            + "\\b(room|patient|passport|phone|mr|mrs|ms|miss)\\b", Pattern.CASE_INSENSITIVE);

    public record OptionRequest(String category, String label) {
    }

    private final JdbcTemplate jdbc;
    private final CurrentUserService currentUser;

    public ClinicalOptionController(JdbcTemplate jdbc, CurrentUserService currentUser) {
        this.jdbc = jdbc;
        this.currentUser = currentUser;
    }

    @GetMapping("/api/clinical-options")
    @PreAuthorize("hasRole('DOCTOR')")
    public Map<String, List<String>> all() {
        Map<String, List<String>> options = new LinkedHashMap<>();
        jdbc.query("SELECT category, label FROM clinical_options ORDER BY category, label_key", rs -> {
            options.computeIfAbsent(rs.getString(1), c -> new ArrayList<>()).add(rs.getString(2));
        });
        return options;
    }

    @PostMapping("/api/clinical-options")
    @PreAuthorize("hasRole('DOCTOR')")
    public OptionRequest add(@RequestBody OptionRequest request, @AuthenticationPrincipal Jwt jwt) {
        String label = request.label() == null ? "" : request.label().trim().replaceAll("\\s+", " ");
        if (request.category() == null || !CATEGORIES.contains(request.category())) throw bad("Unknown field.");
        if (label.length() < 2 || label.length() > 100 || !label.matches(".*\\p{L}{2}.*")) throw bad("Use 2 to 100 characters.");
        if (PERSONAL.matcher(label).find() || namesAPatient(label)) {
            throw bad("Only general medical wording is stored for later. Write details about this patient in the visit text.");
        }
        String key = label.toLowerCase(Locale.ROOT);
        // ON CONFLICT is PostgreSQL only: insert when missing, and the unique constraint settles two requests at once
        try {
            jdbc.update("INSERT INTO clinical_options (category, label, label_key, created_by) SELECT ?, ?, ?, ? "
                            + "WHERE NOT EXISTS (SELECT 1 FROM clinical_options WHERE category = ? AND label_key = ?)",
                    request.category(), label, key, currentUser.require(jwt).getId(), request.category(), key);
        } catch (org.springframework.dao.DuplicateKeyException e) {
            // stored a moment ago by another request – the same value
        }
        return new OptionRequest(request.category(), jdbc.queryForObject(
                "SELECT label FROM clinical_options WHERE category = ? AND label_key = ?", String.class, request.category(), key));
    }

    @DeleteMapping("/api/clinical-options")
    @PreAuthorize("hasRole('DOCTOR')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@RequestParam String category, @RequestParam String label) {
        jdbc.update("DELETE FROM clinical_options WHERE category = ? AND label_key = ?", category,
                label.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT));
    }

    private boolean namesAPatient(String label) {
        String text = " " + label.toLowerCase(Locale.ROOT) + " ";
        return jdbc.queryForList("SELECT full_name FROM patients", String.class).stream()
                .anyMatch(name -> name != null && name.trim().contains(" ") && text.contains(" " + name.trim().toLowerCase(Locale.ROOT) + " "));
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
