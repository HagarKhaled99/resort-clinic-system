package com.resortclinic.backend.auth;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;
import com.resortclinic.backend.support.TestTokens;

/** Change password, "forgot password" request, reset by the doctor / nurse with a temporary password. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestTokens.class)
@Transactional
class PasswordTests {

    @Autowired private MockMvc mockMvc;
    @Autowired private TestTokens tokens;

    private ResultActions login(String username, String password, String role) throws Exception {
        return mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"%s\",\"password\":\"%s\",\"role\":\"%s\"}".formatted(username, password, role)));
    }

    private ResultActions requestReset(String username) throws Exception {
        return mockMvc.perform(post("/api/auth/password-reset-requests").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"" + username + "\"}"));
    }

    private ResultActions changePassword(String token, String current, String next) throws Exception {
        return mockMvc.perform(post("/api/auth/change-password").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"currentPassword\":\"%s\",\"newPassword\":\"%s\"}".formatted(current, next)));
    }

    private Integer firstRequestId(String staffToken) throws Exception {
        String body = mockMvc.perform(get("/api/auth/password-reset-requests").header("Authorization", staffToken))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$[0].id");
    }

    @Test
    void aLoggedInUserChangesTheirPassword() throws Exception {
        changePassword(tokens.nurse(), "1234", "sea-breeze").andExpect(status().isOk());
        login("nurse", "1234", "nurse").andExpect(status().isUnauthorized());
        login("nurse", "sea-breeze", "nurse").andExpect(status().isOk());
    }

    @Test
    void theCurrentPasswordMustBeRight() throws Exception {
        changePassword(tokens.nurse(), "wrong", "sea-breeze").andExpect(status().isBadRequest());
        changePassword(tokens.nurse(), "1234", "12").andExpect(status().isBadRequest());
    }

    @Test
    void changingThePasswordNeedsALogin() throws Exception {
        mockMvc.perform(post("/api/auth/change-password").contentType(MediaType.APPLICATION_JSON)
                .content("{\"currentPassword\":\"1234\",\"newPassword\":\"abcd\"}")).andExpect(status().isUnauthorized());
    }

    @Test
    void anUnknownUsernameGetsTheSameAnswer() throws Exception {
        requestReset("nobody").andExpect(status().isAccepted())
                .andExpect(jsonPath("$.message").value(PasswordController.REQUEST_SENT));
        mockMvc.perform(get("/api/auth/password-reset-requests").header("Authorization", tokens.doctor()))
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void theDoctorResetsTheNurseAndTheNurseMustChooseANewPassword() throws Exception {
        requestReset("nurse").andExpect(status().isAccepted());
        requestReset("nurse").andExpect(status().isAccepted());           // no duplicate

        mockMvc.perform(get("/api/auth/password-reset-requests").header("Authorization", tokens.doctor()))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].username").value("nurse"));
        // the nurse cannot reset staff accounts – she does not even see the request
        mockMvc.perform(get("/api/auth/password-reset-requests").header("Authorization", tokens.nurse()))
                .andExpect(jsonPath("$.length()").value(0));

        Integer id = firstRequestId(tokens.doctor());
        mockMvc.perform(post("/api/auth/password-reset-requests/" + id + "/reset").header("Authorization", tokens.nurse()))
                .andExpect(status().isForbidden());
        String body = mockMvc.perform(post("/api/auth/password-reset-requests/" + id + "/reset")
                        .header("Authorization", tokens.doctor()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String temporary = JsonPath.read(body, "$.temporaryPassword");

        login("nurse", "1234", "nurse").andExpect(status().isUnauthorized());
        String loginBody = login("nurse", temporary, "nurse").andExpect(status().isOk())
                .andExpect(jsonPath("$.user.mustChangePassword").value(true))
                .andReturn().getResponse().getContentAsString();
        String token = "Bearer " + JsonPath.read(loginBody, "$.token");
        changePassword(token, temporary, "new-pass").andExpect(jsonPath("$.mustChangePassword").value(false));

        mockMvc.perform(post("/api/auth/password-reset-requests/" + id + "/reset").header("Authorization", tokens.doctor()))
                .andExpect(status().isConflict());
    }

    @Test
    void theNurseResetsAGuestRoomPassword() throws Exception {
        requestReset("SR-214").andExpect(status().isAccepted());
        Integer id = firstRequestId(tokens.nurse());
        String body = mockMvc.perform(post("/api/auth/password-reset-requests/" + id + "/reset")
                        .header("Authorization", tokens.nurse()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("SR-214"))
                .andReturn().getResponse().getContentAsString();
        login("SR-214", JsonPath.read(body, "$.temporaryPassword"), "patient").andExpect(status().isOk());
    }

    @Test
    void aGuestMayTypeTheirNameOrTheRoomWithoutTheDash() throws Exception {
        requestReset("anna  müller").andExpect(status().isAccepted());   // Anna is checked in to SR-214
        mockMvc.perform(get("/api/auth/password-reset-requests").header("Authorization", tokens.nurse()))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].username").value("SR-214"));
        requestReset("sr214").andExpect(status().isAccepted());          // same account: no second request
        mockMvc.perform(get("/api/auth/password-reset-requests").header("Authorization", tokens.nurse()))
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void aGuestSignsInWithTheirNameAndIsSentToThePatientTabFromAStaffTab() throws Exception {
        login("Anna Müller", "1234", "patient").andExpect(status().isOk())
                .andExpect(jsonPath("$.user.username").value("sr-214"));
        login("sr214", "1234", "patient").andExpect(status().isOk());
        login("Anna Müller", "1234", "doctor").andExpect(status().isUnauthorized())
                .andExpect(status().reason(org.hamcrest.Matchers.containsString("Patient tab and sign in with room SR-214")));
    }

    @Test
    void anEmptyRoomCannotAskForAReset() throws Exception {
        requestReset("CB-108").andExpect(status().isAccepted());
        mockMvc.perform(get("/api/auth/password-reset-requests").header("Authorization", tokens.doctor()))
                .andExpect(jsonPath("$.length()").value(0));
    }
}
