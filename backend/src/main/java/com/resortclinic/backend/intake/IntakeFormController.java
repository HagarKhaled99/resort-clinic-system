package com.resortclinic.backend.intake;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.resortclinic.backend.intake.IntakeRules.Answer;
import com.resortclinic.backend.patient.PatientService;
import com.resortclinic.backend.user.CurrentUserService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 *   POST /api/patients/{id}/intake-forms   nurse/doctor enter the ticked answers of the signed form
 *   GET  /api/patients/{id}/intake-forms   earlier forms of the patient
 * Every Yes/No is mandatory (TA comment 2); the answers update the patient record
 * (allergies, chronic diseases, current medicines) – link "Intake form -> Patient record".
 */
@RestController
public class IntakeFormController {

    public record SaveRequest(
            @NotBlank @Pattern(regexp = "en|ar|de|it|ru|pl") String language,
            @NotBlank @Pattern(regexp = "(?i)FEMALE|MALE") String sex,
            @NotNull LocalDate signedDate,
            @NotEmpty Map<Integer, Answer> answers) {
    }

    public record SavedDto(Long id, Long patientId, String language, LocalDate signedDate, LocalDateTime createdAt,
                           Map<Integer, Answer> answers, List<String> warnings, String suggestedClassification,
                           String allergies, String chronicDiseases, String currentMedicines) {
    }

    private static final TypeReference<Map<Integer, Answer>> ANSWERS = new TypeReference<>() { };

    private final IntakeFormRepository forms;
    private final PatientService patients;
    private final CurrentUserService currentUser;
    private final ObjectMapper json;

    public IntakeFormController(IntakeFormRepository forms, PatientService patients,
                                CurrentUserService currentUser, ObjectMapper json) {
        this.forms = forms;
        this.patients = patients;
        this.currentUser = currentUser;
        this.json = json;
    }

    @PostMapping("/api/patients/{patientId}/intake-forms")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('DOCTOR','NURSE')")
    @Transactional
    public SavedDto save(@PathVariable Long patientId, @Valid @RequestBody SaveRequest r,
                         @AuthenticationPrincipal Jwt jwt) {
        patients.get(patientId);
        Map<Integer, Answer> answers = r.answers();
        List<String> problems = IntakeRules.problems(answers, "FEMALE".equalsIgnoreCase(r.sex()));
        if (!problems.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, String.join(" ", problems));
        }

        String allergies = IntakeRules.allergies(answers);
        String chronic = IntakeRules.chronicDiseases(answers);
        String medicines = IntakeRules.currentMedicines(answers);
        patients.applyIntakeAnswers(patientId, allergies, chronic, medicines);

        IntakeForm saved = forms.save(new IntakeForm(patientId, r.language(), json.writeValueAsString(answers),
                r.signedDate(), currentUser.require(jwt).getId()));
        return new SavedDto(saved.getId(), patientId, saved.getLanguage(), saved.getSignedDate(), saved.getCreatedAt(),
                answers, IntakeRules.warnings(answers), IntakeRules.suggestedClassification(answers),
                allergies, chronic, medicines);
    }

    @GetMapping("/api/patients/{patientId}/intake-forms")
    @PreAuthorize("hasAnyRole('DOCTOR','NURSE')")
    @Transactional(readOnly = true)
    public List<SavedDto> list(@PathVariable Long patientId) {
        return forms.findByPatientIdOrderByCreatedAtDesc(patientId).stream().map(f -> {
            Map<Integer, Answer> answers = json.readValue(f.getAnswers(), ANSWERS);
            return new SavedDto(f.getId(), f.getPatientId(), f.getLanguage(), f.getSignedDate(), f.getCreatedAt(),
                    answers, IntakeRules.warnings(answers), IntakeRules.suggestedClassification(answers),
                    null, null, null);
        }).toList();
    }
}
