package com.resortclinic.backend.push;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import com.resortclinic.backend.support.TestTokens;

/** The doctor turns alerts on for a phone; a new emergency rings it. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestTokens.class)
@Transactional
class PushControllerTests {

    @Autowired private MockMvc mockMvc;
    @Autowired private TestTokens tokens;
    @Autowired private PushSubscriptionRepository subscriptions;
    @MockitoSpyBean private PushService push;

    private static final String PHONE = "{\"endpoint\":\"https://fcm.googleapis.com/fcm/send/phone1\",\"p256dh\":\"BKey\",\"auth\":\"secret\"}";

    @Test
    void theDoctorTurnsAlertsOnAndOff() throws Exception {
        mockMvc.perform(get("/api/push/key").header("Authorization", tokens.doctor())).andExpect(status().isOk());
        mockMvc.perform(post("/api/push/subscriptions").header("Authorization", tokens.doctor())
                .contentType(MediaType.APPLICATION_JSON).content(PHONE)).andExpect(status().isCreated());
        mockMvc.perform(post("/api/push/subscriptions").header("Authorization", tokens.doctor()) // same phone again: one row
                .contentType(MediaType.APPLICATION_JSON).content(PHONE)).andExpect(status().isCreated());
        assertThat(subscriptions.findAll()).hasSize(1);
        mockMvc.perform(delete("/api/push/subscriptions").header("Authorization", tokens.doctor())
                .contentType(MediaType.APPLICATION_JSON).content(PHONE)).andExpect(status().isNoContent());
        assertThat(subscriptions.findAll()).isEmpty();
    }

    @Test
    void onlyTheDoctorCanTurnAlertsOn() throws Exception {
        mockMvc.perform(post("/api/push/subscriptions").header("Authorization", tokens.nurse())
                .contentType(MediaType.APPLICATION_JSON).content(PHONE)).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/push/subscriptions").header("Authorization", tokens.doctor())
                .contentType(MediaType.APPLICATION_JSON)
                .content(PHONE.replace("https://", "http://"))).andExpect(status().isBadRequest());
    }

    @Test
    void aGuestsEmergencyRingsTheDoctor() throws Exception {
        mockMvc.perform(post("/api/emergencies/public").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"Drowning\",\"location\":\"Main pool\",\"description\":\"Child pulled out\",\"phone\":\"+20 1001234567\"}"))
                .andExpect(status().isCreated());
        verify(push).notifyDoctors(contains("Drowning"), contains("Main pool"), eq("/emergency"));
    }
}
