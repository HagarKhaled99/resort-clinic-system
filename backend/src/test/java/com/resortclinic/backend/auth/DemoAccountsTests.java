package com.resortclinic.backend.auth;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;

/** The shared demo logins of the live site keep the password shown on the login page. */
@SpringBootTest(properties = "app.demo-accounts=nurse, SR-214")
@AutoConfigureMockMvc
@Transactional
class DemoAccountsTests {

    @Autowired private MockMvc mockMvc;

    private String token(String username) throws Exception {
        String body = mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"password\":\"1234\"}".formatted(username)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(body, "$.token");
    }

    private ResultActions change(String username) throws Exception {
        return mockMvc.perform(post("/api/auth/change-password").header("Authorization", token(username))
                .contentType(MediaType.APPLICATION_JSON).content("{\"currentPassword\":\"1234\",\"newPassword\":\"abcd1\"}"));
    }

    @Test
    void aDemoAccountKeepsItsPassword() throws Exception {
        change("nurse").andExpect(status().isForbidden())
;
        token("nurse"); // still 1234
    }

    @Test
    void otherAccountsCanStillChangeTheirPassword() throws Exception {
        change("doctor").andExpect(status().isOk());
    }
}
