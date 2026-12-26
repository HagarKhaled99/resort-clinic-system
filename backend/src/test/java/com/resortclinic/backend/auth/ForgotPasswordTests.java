package com.resortclinic.backend.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import com.resortclinic.backend.mail.EmailSender;
import com.resortclinic.backend.support.TestTokens;

/** Forgot password by e-mail code: no reception visit, the code only goes to the e-mail saved at check-in. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestTokens.class)
@Transactional
class ForgotPasswordTests {

    @Autowired private MockMvc mockMvc;
    @Autowired private TestTokens tokens;
    @MockitoBean private EmailSender mail;

    private static final String LEA = "{\"fullName\":\"Lea Wagner\",\"passportNumber\":\"AT9001234\",\"dateOfBirth\":\"1990-04-12\","
            + "\"sex\":\"FEMALE\",\"nationality\":\"Austrian\",\"phone\":\"+43 6641234567\",\"language\":\"de\"}";

    @BeforeEach
    void setUp() {
        when(mail.isConfigured()).thenReturn(true);
        when(mail.sendResetCode(any(), any(), any())).thenReturn(true);
    }

    private void checkIn(String email) throws Exception {
        String mailPart = email == null ? "" : ",\"email\":\"" + email + "\"";
        mockMvc.perform(post("/api/hotel/check-in").header("Authorization", tokens.hotel())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roomId\":\"SR-220\",\"guest\":%s,\"arrivalDate\":\"%s\",\"departureDate\":\"%s\",\"password\":\"start1\"%s}"
                                .formatted(LEA, LocalDate.now(), LocalDate.now().plusDays(5), mailPart)))
                .andExpect(status().isOk());
    }

    private ResultActions askCode(String dob, String document) throws Exception {
        return mockMvc.perform(post("/api/auth/forgot-password").contentType(MediaType.APPLICATION_JSON)
                .content("{\"roomId\":\"sr-220\",\"dateOfBirth\":\"%s\",\"document\":\"%s\"}".formatted(dob, document)));
    }

    private ResultActions confirm(String code, String password) throws Exception {
        return mockMvc.perform(post("/api/auth/forgot-password/confirm").contentType(MediaType.APPLICATION_JSON)
                .content("{\"roomId\":\"SR-220\",\"code\":\"%s\",\"newPassword\":\"%s\"}".formatted(code, password)));
    }

    private ResultActions login(String password) throws Exception {
        return mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"SR-220\",\"password\":\"%s\"}".formatted(password)));
    }

    private String sentCode() {
        ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
        verify(mail).sendResetCode(eq("lea@example.com"), eq("SR-220"), code.capture());
        return code.getValue();
    }

    @Test
    void theCodeGoesToTheSavedEmailAndSetsANewPassword() throws Exception {
        checkIn("Lea@Example.com");
        askCode("1990-04-12", "AT9001234").andExpect(status().isAccepted());
        String code = sentCode();
        assertThat(code).hasSize(6);

        confirm(code, "sunny42").andExpect(status().isOk());
        login("sunny42").andExpect(status().isOk());
        verify(mail).sendPasswordChanged("lea@example.com", "SR-220");
        confirm(code, "again42").andExpect(status().isBadRequest()); // single use
    }

    @Test
    void wrongDetailsGetTheSameAnswerButNoEmail() throws Exception {
        checkIn("lea@example.com");
        askCode("1990-04-13", "AT9001234").andExpect(status().isAccepted())
                .andExpect(jsonPath("$.message").value(ForgotPasswordController.CODE_SENT));
        verify(mail, never()).sendResetCode(anyString(), anyString(), anyString());
    }

    @Test
    void aGuestWithoutEmailGetsNoCode() throws Exception {
        checkIn(null);
        askCode("1990-04-12", "AT9001234").andExpect(status().isAccepted());
        verify(mail, never()).sendResetCode(any(), anyString(), anyString());
    }

    @Test
    void fiveWrongTriesBlockTheCode() throws Exception {
        checkIn("lea@example.com");
        askCode("1990-04-12", "AT9001234");
        String code = sentCode();
        String wrong = code.equals("000000") ? "111111" : "000000";
        for (int i = 0; i < 5; i++) confirm(wrong, "sunny42").andExpect(status().isBadRequest());
        confirm(code, "sunny42").andExpect(status().isBadRequest()); // even the right code no longer works
        login("start1").andExpect(status().isOk());
    }

    @Test
    void withoutEmailSetUpTheGuestIsSentToTheReception() throws Exception {
        when(mail.isConfigured()).thenReturn(false);
        askCode("1990-04-12", "AT9001234").andExpect(status().isServiceUnavailable());
    }

    /** Brevo refuses (e.g. an unknown server address): never "a code was sent" when nothing was sent. */
    @Test
    void aRefusedEmailIsSaidOpenly() throws Exception {
        when(mail.sendResetCode(any(), any(), any())).thenReturn(false);
        checkIn("lea@example.com");
        askCode("1990-04-12", "AT9001234").andExpect(status().isServiceUnavailable())
                .andExpect(status().reason(ForgotPasswordController.NOT_SENT));
    }
}
