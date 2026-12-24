package com.resortclinic.backend.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;

/** "Keep me signed in": 30 days for the doctor / nurse on their own phone, never longer than 8 hours for anyone else. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class RememberMeTests {

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtDecoder decoder;

    private Duration lifetime(String username, boolean remember) throws Exception {
        String body = mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"password\":\"1234\",\"remember\":%s}".formatted(username, remember)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        Instant expires = decoder.decode(JsonPath.read(body, "$.token")).getExpiresAt();
        return Duration.between(Instant.now(), expires);
    }

    @Test
    void theDoctorStaysSignedInFor30Days() throws Exception {
        assertThat(lifetime("doctor", true)).isGreaterThan(Duration.ofDays(29));
        assertThat(lifetime("doctor", false)).isLessThanOrEqualTo(Duration.ofHours(8));
    }

    @Test
    void theHotelDeskNeverGetsALongSession() throws Exception {
        assertThat(lifetime("hotel", true)).isLessThanOrEqualTo(Duration.ofHours(8));
    }
}
