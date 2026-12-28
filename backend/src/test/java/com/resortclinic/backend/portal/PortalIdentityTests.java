package com.resortclinic.backend.portal;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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

import com.jayway.jsonpath.JsonPath;
import com.resortclinic.backend.mail.EmailSender;
import com.resortclinic.backend.support.Portal;
import com.resortclinic.backend.support.TestTokens;

/** The personal portal PIN inside a shared room login – owned and recovered by the clinic, never by the hotel. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestTokens.class)
@Transactional
class PortalIdentityTests {

    private static final LocalDate TODAY = LocalDate.now();

    @Autowired private MockMvc mockMvc;
    @Autowired private TestTokens tokens;
    @Autowired private org.springframework.jdbc.core.JdbcTemplate jdbc;
    @Autowired private jakarta.persistence.EntityManager entityManager;
    @MockitoBean private EmailSender mail;

    private Portal portal;
    private String room;
    private Portal.Person nora;
    private Portal.Person erik;

    @BeforeEach
    void twoAdultsShareARoom() throws Exception {
        portal = new Portal(mockMvc, tokens);
        room = portal.checkIn("SR-121", """
                {"fullName":"Nora Lind","passportNumber":"SE7712001","dateOfBirth":"1977-12-01","sex":"FEMALE","nationality":"Swedish","phone":"+46 701234567"}""", """
                {"fullName":"Erik Lind","passportNumber":"SE7503112","dateOfBirth":"1975-03-11","sex":"MALE","nationality":"Swedish"}""");
        nora = portal.register(room, "Nora Lind", "1977-12-01", "SE7712001", "1234", null);
        erik = portal.register(room, "Erik Lind", "1975-03-11", "SE7503112", "5678", null);
    }

    private ResultActions setUp(String name, String code, String dob, String pin) throws Exception {
        return mockMvc.perform(post("/api/room/guests/" + portal.ref(room, name) + "/identity/setup").header("Authorization", room)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"%s\",\"dateOfBirth\":\"%s\",\"pin\":\"%s\"}".formatted(code, dob, pin)));
    }

    private ResultActions forgot(String name, String dob) throws Exception {
        return mockMvc.perform(post("/api/room/guests/" + portal.ref(room, name) + "/identity/forgot").header("Authorization", room)
                .contentType(MediaType.APPLICATION_JSON).content("{\"dateOfBirth\":\"" + dob + "\"}"));
    }

    @Test
    void theRightPinOpensOnlyThatPersonsRecords() throws Exception {
        portal.verify(room, "Nora Lind", "5678").andExpect(status().isUnauthorized()); // Erik's PIN does not open Nora
        String token = JsonPath.read(portal.verify(room, "Nora Lind", "1234").andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.token");
        mockMvc.perform(get("/api/patients/mine").header("Authorization", room).header("X-Identity-Token", token))
                .andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].fullName").value("Nora Lind"));
        mockMvc.perform(get("/api/patients/mine").header("Authorization", room)).andExpect(jsonPath("$").isEmpty());
        mockMvc.perform(get("/api/patients/mine").header("Authorization", room).header("X-Identity-Token", "not-a-token"))
                .andExpect(jsonPath("$").isEmpty());
    }

    /** The hotel can reset the room password – that must never open medical information. */
    @Test
    void aNewRoomPasswordFromTheHotelOpensNoMedicalInformation() throws Exception {
        String temporary = JsonPath.read(mockMvc.perform(post("/api/hotel/rooms/SR-121/password").header("Authorization", tokens.hotel()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.temporaryPassword");
        String login = "Bearer " + JsonPath.read(mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"SR-121\",\"password\":\"%s\",\"role\":\"patient\"}".formatted(temporary)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.token");
        mockMvc.perform(get("/api/patients/me").header("Authorization", login).header("X-Patient-Id", nora.patientId()))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/patients/mine").header("Authorization", login)).andExpect(jsonPath("$").isEmpty());
        // and the hotel has no way to a PIN
        mockMvc.perform(post("/api/patients/" + nora.patientId() + "/pin-code").header("Authorization", tokens.hotel())).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/patients/" + nora.patientId() + "/portal-access").header("Authorization", tokens.hotel())).andExpect(status().isForbidden());
    }

    @Test
    void fiveWrongTriesLockThePersonFor15Minutes() throws Exception {
        for (int i = 0; i < 5; i++) portal.verify(room, "Nora Lind", "0000").andExpect(status().isUnauthorized());
        portal.verify(room, "Nora Lind", "1234").andExpect(status().isTooManyRequests()); // even the right PIN, while locked
        portal.verify(room, "Erik Lind", "5678").andExpect(status().isOk());              // Erik is not affected
    }

    @Test
    void theIdentityTokenIsNeverALoginToken() throws Exception {
        for (String url : new String[] {"/api/patients/mine", "/api/room/guests"}) {
            mockMvc.perform(get(url).header("Authorization", "Bearer " + nora.identity())).andExpect(status().is4xxClientError());
        }
    }

    @Test
    void aForgottenPinIsReplacedWithACodeToTheEmailTheClinicHas() throws Exception {
        when(mail.isConfigured()).thenReturn(true);
        when(mail.sendPinCode(any(), any(), any(), any())).thenReturn(true);
        String same = forgot("Nora Lind", "1977-12-02").andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString();
        verify(mail, never()).sendPinCode(any(), any(), any(), any()); // wrong date of birth: same answer, no mail
        forgot("Nora Lind", "1977-12-01").andExpect(status().isAccepted())
                .andExpect(jsonPath("$.message").value(JsonPath.<String>read(same, "$.message")));
        ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
        verify(mail).sendPinCode(eq("own@example.com"), any(), eq("Nora Lind"), code.capture());
        forgot("Nora Lind", "1977-12-01");
        verify(mail).sendPinCode(any(), any(), any(), any()); // not a second mail at once

        portal.verify(room, "Nora Lind", "1234").andExpect(status().isOk()); // the old PIN works until a new one is set
        setUp("Nora Lind", "WRONG234", "1977-12-01", "4321").andExpect(status().isUnauthorized());
        setUp("Nora Lind", code.getValue(), "1977-12-01", "43").andExpect(status().isBadRequest());
        setUp("Nora Lind", code.getValue(), "1977-12-01", "4321").andExpect(status().isOk());
        setUp("Nora Lind", code.getValue(), "1977-12-01", "4321").andExpect(status().isUnauthorized()); // single use
        // the token made with the old PIN stopped working
        mockMvc.perform(get("/api/patients/mine").header("Authorization", room).header("X-Identity-Token", nora.identity()))
                .andExpect(jsonPath("$").isEmpty());
        portal.verify(room, "Erik Lind", "5678").andExpect(status().isOk());
    }

    @Test
    void onlyTheNurseGivesACodeInPerson() throws Exception {
        mockMvc.perform(post("/api/patients/" + erik.patientId() + "/pin-code").header("Authorization", tokens.doctor())).andExpect(status().isForbidden());
        String code = JsonPath.read(mockMvc.perform(post("/api/patients/" + erik.patientId() + "/pin-code").header("Authorization", tokens.nurse()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.code");
        portal.verify(room, "Erik Lind", "5678").andExpect(status().isConflict())
                .andExpect(status().reason(containsString("ask the nurse")));
        setUp("Nora Lind", code, "1977-12-01", "4321").andExpect(status().isUnauthorized()); // the code is Erik's
        setUp("Erik Lind", code.toLowerCase(), "1975-03-11", "8765").andExpect(status().isOk());
        portal.verify(room, "Erik Lind", "8765").andExpect(status().isOk());
    }

    @Test
    void aForgottenPinWithoutEmailGoesToTheNurseNotToTheDoctor() throws Exception {
        when(mail.isConfigured()).thenReturn(true);
        jdbc.update("UPDATE patients SET email = NULL WHERE id = ?", erik.patientId());
        entityManager.clear();
        String mine = "$[?(@.patientId == " + erik.patientId() + ")]";
        forgot("Erik Lind", "1975-03-12").andExpect(status().isAccepted()); // wrong date of birth: no request
        mockMvc.perform(get("/api/pin-requests").header("Authorization", tokens.nurse())).andExpect(jsonPath(mine).isEmpty());

        forgot("Erik Lind", "1975-03-11").andExpect(status().isAccepted());
        verify(mail, never()).sendPinCode(any(), any(), any(), any());
        mockMvc.perform(get("/api/pin-requests").header("Authorization", tokens.nurse())).andExpect(status().isOk())
                .andExpect(jsonPath(mine + ".name").value("Erik Lind")).andExpect(jsonPath(mine + ".room").value("SR-121"));
        for (String other : new String[] {tokens.doctor(), tokens.hotel(), room}) {
            mockMvc.perform(get("/api/pin-requests").header("Authorization", other)).andExpect(status().isForbidden());
        }
        // the nurse gives the code: the request is answered
        mockMvc.perform(post("/api/patients/" + erik.patientId() + "/pin-code").header("Authorization", tokens.nurse())).andExpect(status().isOk());
        mockMvc.perform(get("/api/pin-requests").header("Authorization", tokens.nurse())).andExpect(jsonPath(mine).isEmpty());
    }

    /** Alone in the room: the PIN is entered once per sign-in, until a second person checks in to the room. */
    @Test
    void somebodyAloneInTheRoomKeepsTheIdentityUntilTheRoomIsShared() throws Exception {
        String login = portal.checkIn("SR-124", """
                {"fullName":"Lea Wagner","passportNumber":"U1234567","dateOfBirth":"1990-04-12","sex":"FEMALE","nationality":"Austrian","phone":"+43 6641234567"}""");
        portal.register(login, "Lea Wagner", "1990-04-12", "U1234567", "2468", null);
        portal.verify(login, "Lea Wagner", "0000").andExpect(status().isUnauthorized()); // still protected
        String token = JsonPath.read(portal.verify(login, "Lea Wagner", "2468").andExpect(status().isOk())
                .andExpect(jsonPath("$.alone").value(true)).andExpect(jsonPath("$.expiresInMinutes").value(30 * 24 * 60))
                .andReturn().getResponse().getContentAsString(), "$.token");
        mockMvc.perform(get("/api/patients/mine").header("Authorization", login).header("X-Identity-Token", token)).andExpect(jsonPath("$.length()").value(1));

        jdbc.update("INSERT INTO hotel.guest_stays (guest_ref, full_name, date_of_birth, sex, nationality, room, hotel, arrival_date, planned_departure, room_account_id)"
                + " SELECT ?, 'Second Person', DATE '1980-01-01', 'MALE', 'German', room, hotel, arrival_date, planned_departure, room_account_id"
                + " FROM hotel.guest_stays WHERE room = 'SR-124' AND checked_out_at IS NULL", java.util.UUID.randomUUID().toString());
        entityManager.clear();
        mockMvc.perform(get("/api/patients/mine").header("Authorization", login).header("X-Identity-Token", token)).andExpect(jsonPath("$").isEmpty());
        portal.verify(login, "Lea Wagner", "2468").andExpect(jsonPath("$.alone").value(false)).andExpect(jsonPath("$.expiresInMinutes").value(30));
    }

    @Test
    void bookingForAnotherAdultNeedsTheirPin() throws Exception {
        String booking = "{\"date\":\"" + TODAY.plusDays(1) + "\",\"time\":\"09:00\",\"reason\":\"Check-up\"}";
        mockMvc.perform(post("/api/appointments").header("Authorization", room).header("X-Patient-Id", erik.patientId())
                        .header("X-Identity-Token", nora.identity()).contentType(MediaType.APPLICATION_JSON).content(booking))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/appointments").header("Authorization", room).header("X-Patient-Id", erik.patientId())
                        .header("X-Identity-Token", erik.identity()).contentType(MediaType.APPLICATION_JSON).content(booking))
                .andExpect(status().isCreated());
    }

    /** A new PIN needs no reception: the verification code comes by e-mail. */
    @Test
    void aNewPatientGetsAVerificationCodeByEmailAndChoosesThePinWithIt() throws Exception {
        when(mail.isConfigured()).thenReturn(true);
        String login = portal.checkIn("SR-122", """
                {"fullName":"Lea Wagner","passportNumber":"U1234567","dateOfBirth":"1990-04-12","sex":"FEMALE","nationality":"Austrian","phone":"+43 6641234567"}""");
        String details = Portal.details("1990-04-12", "U1234567", null);
        // the mail service refuses: said openly (the person can choose a PIN at once instead)
        portal.registerCall(login, "Lea Wagner", details, null).andExpect(status().isServiceUnavailable());

        when(mail.sendPinCode(any(), any(), any(), any())).thenReturn(true);
        // another person of the test: the refused registration above is only rolled back outside this test's transaction
        String max = portal.checkIn("SR-123", """
                {"fullName":"Max Wagner","passportNumber":"U1234568","dateOfBirth":"1988-04-12","sex":"MALE","nationality":"Austrian","phone":"+43 6641234567"}""");
        portal.registerCall(max, "Max Wagner", Portal.details("1988-04-12", "U1234568", null), null).andExpect(status().isCreated())
                .andExpect(jsonPath("$.codeSent").value(true)).andExpect(jsonPath("$.identity").isEmpty());
        ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
        verify(mail).sendPinCode(eq("own@example.com"), any(), eq("Max Wagner"), code.capture());
        mockMvc.perform(get("/api/patients/mine").header("Authorization", max)).andExpect(jsonPath("$").isEmpty()); // nothing opens before the code
        room = max;
        setUp("Max Wagner", code.getValue(), "1988-04-12", "2468").andExpect(status().isOk());
        portal.verify(max, "Max Wagner", "2468").andExpect(status().isOk());
    }

    @Test
    void aForgottenPinSaysSoWhenTheEmailCannotBeSent() throws Exception {
        when(mail.isConfigured()).thenReturn(true); // configured, but Brevo refuses
        forgot("Nora Lind", "1977-12-01").andExpect(status().isServiceUnavailable());
    }
}
