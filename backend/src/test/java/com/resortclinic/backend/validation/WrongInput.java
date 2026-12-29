package com.resortclinic.backend.validation;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;

import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import com.jayway.jsonpath.JsonPath;

/** Sends a form with one wrong field and checks the answer: 400, a sentence for the user, nothing technical in it. */
final class WrongInput {

    private final MockMvc mvc;

    WrongInput(MockMvc mvc) {
        this.mvc = mvc;
    }

    /** A valid form (JSON object) with one field replaced; the value is raw JSON, e.g. "\"1700-01-01\"" or "null". */
    static String with(Map<String, String> form, String field, String rawValue) {
        Map<String, String> changed = new HashMap<>(form);
        changed.put(field, rawValue);
        return json(changed);
    }

    static String json(Map<String, String> form) {
        return "{" + String.join(",", form.entrySet().stream().map(e -> "\"" + e.getKey() + "\":" + e.getValue()).toList()) + "}";
    }

    int status(HttpMethod method, String url, String login, String body) throws Exception {
        return send(method, url, login, body).getStatus();
    }

    void refused(HttpMethod method, String url, String login, String body, String expected) throws Exception {
        var response = send(method, url, login, body);
        String answer = response.getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(response.getStatus()).as(body + " -> " + answer).isEqualTo(400);
        // a refusal of a service (ResponseStatusException) becomes JSON only in the real server; here it is the error message
        String message = answer.isEmpty() ? response.getErrorMessage() : JsonPath.read(answer, "$.message");
        assertThat(message).contains(expected).endsWith(".")
                .doesNotContain("Validation failed", "Exception", "java.", "org.", "JSON", "null");
    }

    private org.springframework.mock.web.MockHttpServletResponse send(HttpMethod method, String url, String login, String body) throws Exception {
        var request = MockMvcRequestBuilders.request(method, url).header("Authorization", login);
        if (body != null) request.contentType(MediaType.APPLICATION_JSON).content(body);
        return mvc.perform(request).andReturn().getResponse();
    }
}
