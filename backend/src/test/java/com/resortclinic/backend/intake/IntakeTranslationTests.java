package com.resortclinic.backend.intake;

import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.jayway.jsonpath.JsonPath;
import com.resortclinic.backend.ai.TranslationService;
import com.resortclinic.backend.support.TestTokens;
import com.resortclinic.backend.user.Role;
import com.resortclinic.backend.user.User;
import com.resortclinic.backend.user.UserRepository;

/**
 * The patient types allergies and medicines in their own language; the doctor reads them in English, with the
 * patient's own words next to them (user feedback, Dec 2026). The AI is faked here.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestTokens.class)
@Transactional
class IntakeTranslationTests {

    @Autowired private MockMvc mockMvc;
    @Autowired private TestTokens tokens;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private UserRepository users;
    @MockitoBean private TranslationService translation;

    private Long ivan;
    private String patient;

    @BeforeEach
    void signIn() {
        ivan = jdbc.queryForObject("SELECT id FROM patients WHERE full_name = 'Ivan Petrov'", Long.class);
        users.save(User.patientAccount("Ivan Petrov", "test-ivan-translate", "-", ivan));
        patient = tokens.bearer("test-ivan-translate", "Ivan Petrov", Role.PATIENT);
    }

    /** Russian form: food allergy "nuts" and a medicine, everything else NO. */
    private static String russianForm() {
        Map<Integer, String> answers = new TreeMap<>();
        for (int q = 1; q <= 31; q++) answers.put(q, "{\"answer\":\"NO\"}");
        answers.put(17, "{\"answer\":\"YES\",\"details\":\"Орехи\"}");
        answers.put(19, "{\"answer\":\"YES\",\"details\":\"Аспирин кардио 100 мг\"}");
        StringBuilder json = new StringBuilder();
        answers.forEach((q, a) -> json.append(json.isEmpty() ? "" : ",").append('"').append(q).append("\":").append(a));
        return "{\"language\":\"ru\",\"sex\":\"MALE\",\"answers\":{" + json + "}}";
    }

    @Test
    @SuppressWarnings("unchecked")
    void typedAnswersAreTranslatedForTheDoctorAndTheOriginalIsKept() throws Exception {
        Map<String, String> english = Map.of("Орехи", "Nuts", "Аспирин кардио 100 мг", "Aspirin cardio 100 mg");
        when(translation.provider()).thenReturn("gemini");
        when(translation.translateAll(anyList(), eq("ru"), eq("en")))
                .thenAnswer(call -> ((List<String>) call.getArgument(0)).stream().map(english::get).toList());

        String body = mockMvc.perform(post("/api/patients/me/intake-forms").header("Authorization", patient)
                        .contentType(MediaType.APPLICATION_JSON).content(russianForm()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.answers['17'].details").value("Nuts"))
                .andExpect(jsonPath("$.answers['17'].original").value("Орехи"))
                .andExpect(jsonPath("$.allergies").value("Food: Nuts"))
                .andExpect(jsonPath("$.currentMedicines").value("Aspirin cardio 100 mg"))
                .andExpect(jsonPath("$.notTranslated").value(false))
                .andReturn().getResponse().getContentAsString();
        Integer id = JsonPath.read(body, "$.id");

        // after the review, the record has the English words
        mockMvc.perform(patch("/api/intake-forms/" + id + "/verify").header("Authorization", tokens.nurse()))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/patients/" + ivan).header("Authorization", tokens.doctor()))
                .andExpect(jsonPath("$.allergies").value("Food: Nuts"));
        // and the whole form, with the patient's own words, is on the patient's record
        mockMvc.perform(get("/api/patients/" + ivan + "/intake-forms").header("Authorization", tokens.doctor()))
                .andExpect(jsonPath("$[0].answers['19'].original").value("Аспирин кардио 100 мг"));
    }

    @Test
    void withoutTheAiTheFormIsStillSavedUntranslated() throws Exception {
        when(translation.provider()).thenReturn("gemini");
        when(translation.translateAll(anyList(), eq("ru"), eq("en")))
                .thenThrow(new ResponseStatusException(HttpStatus.BAD_GATEWAY, "quota used up"));

        mockMvc.perform(post("/api/patients/me/intake-forms").header("Authorization", patient)
                        .contentType(MediaType.APPLICATION_JSON).content(russianForm()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.answers['17'].details").value("Орехи"))
                .andExpect(jsonPath("$.notTranslated").value(true));
    }
}
