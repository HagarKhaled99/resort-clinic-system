package com.resortclinic.backend.stay;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.resortclinic.backend.support.TestTokens;

/** G2: individual identity inside a shared room login – the personal portal PIN, enforced by the backend. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestTokens.class)
@Transactional
class RoomIdentityTests {

    private static final LocalDate TODAY = LocalDate.now();
    private static final String ADULT_A = """
            {"fullName":"Nora Lind","passportNumber":"SE7712001","dateOfBirth":"1977-12-01","sex":"FEMALE","nationality":"Swedish","phone":"+46 701234567"}""";
    private static final String ADULT_B = """
            {"fullName":"Erik Lind","passportNumber":"SE7503112","dateOfBirth":"1975-03-11","sex":"MALE","nationality":"Swedish"}""";

    @Autowired private MockMvc mockMvc;
    @Autowired private jakarta.persistence.EntityManager setupEm;
    @Autowired private TestTokens tokens;
    @Autowired private org.springframework.jdbc.core.JdbcTemplate jdbc;
    @org.springframework.test.context.bean.override.mockito.MockitoBean private com.resortclinic.backend.mail.EmailSender mail;

    private String room;
    private Number nora;
    private Number erik;

    @BeforeEach
    void checkInTwoAdults() throws Exception {
        mockMvc.perform(post("/api/hotel/check-in").header("Authorization", tokens.hotel()).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"roomId":"SR-121","arrivalDate":"%s","departureDate":"%s","password":"lind-pass","guest":%s,"companions":[%s]}"""
                                .formatted(TODAY, TODAY.plusDays(5), ADULT_A, ADULT_B)))
                .andExpect(status().isOk());
        String login = mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"SR-121\",\"password\":\"lind-pass\",\"role\":\"patient\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        room = "Bearer " + JsonPath.read(login, "$.token");
        String guests = mockMvc.perform(get("/api/room/guests").header("Authorization", room)).andReturn().getResponse().getContentAsString();
        nora = JsonPath.<java.util.List<Number>>read(guests, "$[?(@.name == 'Nora Lind')].stayId").get(0);
        erik = JsonPath.<java.util.List<Number>>read(guests, "$[?(@.name == 'Erik Lind')].stayId").get(0);
        com.resortclinic.backend.SetupCodes.give(jdbc, setupEm, nora);
        com.resortclinic.backend.SetupCodes.give(jdbc, setupEm, erik);
    }

    private ResultActions setUp(Number stay, String dob, String document, String pin) throws Exception {
        return setUpWith(com.resortclinic.backend.SetupCodes.CODE, stay, dob, document, pin);
    }

    private ResultActions setUpWith(String code, Number stay, String dob, String document, String pin) throws Exception {
        return mockMvc.perform(post("/api/room/guests/" + stay + "/identity/setup").header("Authorization", room)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"setupCode\":\"" + code + "\",\"dateOfBirth\":\"%s\",\"document\":\"%s\",\"pin\":\"%s\"}".formatted(dob, document, pin)));
    }

    private ResultActions verify(Number stay, String pin) throws Exception {
        return mockMvc.perform(post("/api/room/guests/" + stay + "/identity").header("Authorization", room)
                .contentType(MediaType.APPLICATION_JSON).content("{\"pin\":\"" + pin + "\"}"));
    }

    @Test
    void thePinIsSetOnlyWithTheDetailsFromTheHotelCheckIn() throws Exception {
        setUp(nora, "1977-12-02", "SE7712001", "1234").andExpect(status().isUnauthorized()); // wrong date of birth
        setUp(nora, "1977-12-01", "SE0000000", "1234").andExpect(status().isUnauthorized()); // wrong passport
        setUp(nora, "1977-12-01", "SE7712001", "12").andExpect(status().isBadRequest());     // too short
        setUp(nora, "1977-12-01", "se 7712001", "1234").andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.expiresInMinutes").value(30));
        setUp(nora, "1977-12-01", "SE7712001", "9999").andExpect(status().isConflict()); // already set: cannot be replaced
    }

    @Test
    void theRightPinOpensOnlyThatPersonsRecords() throws Exception {
        setUp(nora, "1977-12-01", "SE7712001", "1234").andExpect(status().isOk());
        setUp(erik, "1975-03-11", "SE7503112", "5678").andExpect(status().isOk());

        verify(nora, "5678").andExpect(status().isUnauthorized()); // Erik's PIN does not open Nora
        String token = JsonPath.read(verify(nora, "1234").andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.token");
        mockMvc.perform(get("/api/patients/mine").header("Authorization", room).header("X-Identity-Token", token))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].fullName").value("Nora Lind"));
        mockMvc.perform(get("/api/patients/mine").header("Authorization", room)).andExpect(jsonPath("$").isEmpty());
        mockMvc.perform(get("/api/patients/mine").header("Authorization", room).header("X-Identity-Token", "not-a-token"))
                .andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void fiveWrongTriesLockThePersonFor15Minutes() throws Exception {
        setUp(nora, "1977-12-01", "SE7712001", "1234").andExpect(status().isOk());
        for (int i = 0; i < 5; i++) verify(nora, "0000").andExpect(status().isUnauthorized());
        verify(nora, "1234").andExpect(status().isTooManyRequests()); // even the right PIN, while locked
        verify(erik, "1111").andExpect(status().isConflict()); // Erik is not affected (no PIN set yet)
    }

    @Test
    void theIdentityTokenIsNeverALoginToken() throws Exception {
        String token = JsonPath.read(setUp(nora, "1977-12-01", "SE7712001", "1234").andReturn().getResponse().getContentAsString(), "$.token");
        mockMvc.perform(get("/api/patients/mine").header("Authorization", "Bearer " + token)).andExpect(status().is4xxClientError());
        mockMvc.perform(get("/api/room/guests").header("Authorization", "Bearer " + token)).andExpect(status().is4xxClientError());
    }

    private ResultActions forgot(Number stay, String dob, String document) throws Exception {
        return mockMvc.perform(post("/api/room/guests/" + stay + "/identity/forgot").header("Authorization", room)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"dateOfBirth\":\"%s\",\"document\":\"%s\"}".formatted(dob, document)));
    }

    @Test
    void aForgottenPinIsEmailedAtOnceWithoutApproval() throws Exception {
        setUp(nora, "1977-12-01", "SE7712001", "1234").andExpect(status().isOk());
        setUp(erik, "1975-03-11", "SE7503112", "5678").andExpect(status().isOk());
        jdbc.update("UPDATE guest_stays SET email = 'nora@example.com' WHERE id = ?", nora.longValue());
        setupEm.clear();
        org.mockito.Mockito.when(mail.isConfigured()).thenReturn(true);
        String roomHash = jdbc.queryForObject("SELECT password_hash FROM users WHERE username = 'sr-121'", String.class);

        // the clinic no longer manages guest PINs
        mockMvc.perform(post("/api/patients/1/portal-pin/clear").header("Authorization", tokens.nurse()))
                .andExpect(status().is4xxClientError());
        forgot(nora, "1977-12-02", "SE7712001").andExpect(status().isUnauthorized()); // wrong details: nothing is sent
        forgot(nora, "1977-12-01", "SE7712001").andExpect(status().isAccepted())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("sent to your e-mail")));

        org.mockito.ArgumentCaptor<String> code = org.mockito.ArgumentCaptor.forClass(String.class);
        org.mockito.Mockito.verify(mail).sendPinCode(org.mockito.ArgumentMatchers.eq("nora@example.com"),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq("Nora Lind"), code.capture());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM password_reset_requests", Long.class)).isZero(); // no approval
        verify(nora, "1234").andExpect(status().isConflict());  // the old PIN no longer works
        verify(erik, "5678").andExpect(status().isOk());        // Erik is not affected
        assertThat(jdbc.queryForObject("SELECT password_hash FROM users WHERE username = 'sr-121'", String.class))
                .isEqualTo(roomHash);                            // nor is the room password
        setUpWith(code.getValue(), nora, "1977-12-01", "SE7712001", "4321").andExpect(status().isOk());
        setUpWith(code.getValue(), nora, "1977-12-01", "SE7712001", "4321").andExpect(status().isConflict()); // single use
    }

    @Test
    void aGuestWithoutOwnEmailGetsTheCodeAtAFamilyMembersEmail() throws Exception {
        setUp(erik, "1975-03-11", "SE7503112", "5678").andExpect(status().isOk());
        jdbc.update("UPDATE guest_stays SET email = 'nora@example.com' WHERE id = ?", nora.longValue());
        setupEm.clear();
        org.mockito.Mockito.when(mail.isConfigured()).thenReturn(true);

        forgot(erik, "1975-03-11", "SE7503112").andExpect(status().isAccepted())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("sent to your e-mail")));
        // Erik has no e-mail: the code for HIS PIN goes to the e-mail of Nora, who shares the room
        org.mockito.Mockito.verify(mail).sendPinCode(org.mockito.ArgumentMatchers.eq("nora@example.com"),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq("Erik Lind"), org.mockito.ArgumentMatchers.any());
        verify(erik, "5678").andExpect(status().isConflict()); // only Erik's PIN was reset
    }

    @Test
    void aGuestWithoutEmailGetsANewPinCodeInPersonAtTheDesk() throws Exception {
        setUp(erik, "1975-03-11", "SE7503112", "5678").andExpect(status().isOk());
        forgot(erik, "1975-03-11", "SE7503112").andExpect(status().isAccepted())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("passport / ID")));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM password_reset_requests", Long.class)).isZero();

        String coralBay = tokens.bearer("coralbay", "Coral Bay Hotel reception", com.resortclinic.backend.user.Role.HOTEL);
        mockMvc.perform(post("/api/hotel/guests/" + erik + "/pin-code").header("Authorization", coralBay))
                .andExpect(status().isForbidden()); // another hotel
        mockMvc.perform(post("/api/hotel/guests/" + erik + "/pin-code").header("Authorization", tokens.doctor()))
                .andExpect(status().isForbidden()); // never the clinic
        String result = mockMvc.perform(post("/api/hotel/guests/" + erik + "/pin-code").header("Authorization", tokens.hotel()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.guestName").value("Erik Lind"))
                .andReturn().getResponse().getContentAsString();
        verify(erik, "5678").andExpect(status().isConflict()); // the old PIN no longer works
        setUpWith(JsonPath.read(result, "$.code"), erik, "1975-03-11", "SE7503112", "8642").andExpect(status().isOk());
    }

    @Test
    void oneOpenAppointmentPerPersonAndDay() throws Exception {
        String token = JsonPath.read(setUp(nora, "1977-12-01", "SE7712001", "1234").andReturn().getResponse().getContentAsString(), "$.token");
        Number patient = JsonPath.read(mockMvc.perform(get("/api/patients/mine").header("Authorization", room)
                .header("X-Identity-Token", token)).andReturn().getResponse().getContentAsString(), "$[0].id");
        String day = TODAY.plusDays(1).toString();
        for (String[] t : new String[][] {{"09:00", "201"}, {"09:30", "409"}}) {
            mockMvc.perform(post("/api/appointments").header("Authorization", room).header("X-Patient-Id", patient.toString())
                            .header("X-Identity-Token", token).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"date\":\"" + day + "\",\"time\":\"" + t[0] + "\",\"reason\":\"Check-up\"}"))
                    .andExpect(status().is(Integer.parseInt(t[1])));
        }
    }

    @Test
    void anotherAdultCannotSetThePinWithoutThePersonsOwnSetupCode() throws Exception {
        // the room list no longer shows the details the identity check asks for
        mockMvc.perform(get("/api/room/guests").header("Authorization", room))
                .andExpect(jsonPath("$[0].dateOfBirth").doesNotExist())
                .andExpect(jsonPath("$[0].passportNumber").doesNotExist());
        // Erik knows Nora's birthday and passport, but not her setup code
        setUpWith("WRONG123", nora, "1977-12-01", "SE7712001", "1234").andExpect(status().isUnauthorized());
        setUp(nora, "1977-12-01", "SE7712001", "1234").andExpect(status().isOk());
        // the code is used up: it cannot be used again
        jdbc.update("UPDATE patients SET portal_pin_hash = NULL WHERE id = (SELECT patient_id FROM guest_stays WHERE id = ?)", nora.longValue());
        setUp(nora, "1977-12-01", "SE7712001", "1234").andExpect(status().isConflict());
    }

    @Test
    void theReceptionGetsOneCodePerGuestAtCheckIn() throws Exception {
        String result = mockMvc.perform(post("/api/hotel/check-in").header("Authorization", tokens.hotel()).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"roomId":"SR-122","arrivalDate":"%s","departureDate":"%s","password":"pair-pass","guest":%s,"companions":[%s]}"""
                                .formatted(TODAY, TODAY.plusDays(5),
                                        ADULT_A.replace("Nora", "Anna").replace("SE7712001", "SE7712009").replace("+46 701234567", "+46 701234500"),
                                        ADULT_B.replace("Erik", "Olof").replace("SE7503112", "SE7503119"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pinSetupCodes.length()").value(2))
                .andReturn().getResponse().getContentAsString();
        String code = JsonPath.read(result, "$.pinSetupCodes[0].code");
        Number stay = JsonPath.read(result, "$.pinSetupCodes[0].stayId");
        String login = mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"SR-122\",\"password\":\"pair-pass\",\"role\":\"patient\"}"))
                .andReturn().getResponse().getContentAsString();
        room = "Bearer " + JsonPath.read(login, "$.token");
        setUpWith(code, stay, "1977-12-01", "SE7712009", "1234").andExpect(status().isOk());
    }

    @Test
    void visitReportsShowTheConfirmedDiagnosisMedicinesInstructionsAndFollowUpOnlyWithThePin() throws Exception {
        String verified = setUp(nora, "1977-12-01", "SE7712001", "1234").andReturn().getResponse().getContentAsString();
        String noraToken = JsonPath.read(verified, "$.token");
        Number patient = JsonPath.read(verified, "$.patientId");
        // the visit is started from Nora's own booking, which is then linked to the visit as well
        Number booking = JsonPath.read(mockMvc.perform(post("/api/appointments").header("Authorization", room)
                        .header("X-Patient-Id", patient.toString()).header("X-Identity-Token", noraToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"date\":\"" + TODAY.plusDays(1) + "\",\"time\":\"10:00\",\"reason\":\"Sore throat\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        mockMvc.perform(post("/api/encounters").header("Authorization", tokens.doctor()).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"patientId":%d,"complaint":"Sore throat","classification":"Respiratory","diagnosis":"Pharyngitis",
                                 "diagnosisStatus":"CONFIRMED","treatment":"Rest","instructions":"Drink warm fluids",
                                 "notes":"internal note","examination":"red throat","fromFollowUpId":%d,
                                 "followUp":{"date":"%s","time":"09:30","reason":"Throat check"}}"""
                                .formatted(patient.longValue(), booking.longValue(), TODAY.plusDays(2))))
                .andExpect(status().isCreated());
        // without the PIN: nothing
        mockMvc.perform(get("/api/patients/me/visit-reports").header("Authorization", room).header("X-Patient-Id", patient.toString()))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/patients/me/visit-reports").header("Authorization", room).header("X-Patient-Id", patient.toString())
                        .header("X-Identity-Token", noraToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].diagnosis").value("Pharyngitis"))
                .andExpect(jsonPath("$[0].diagnosisFinal").value(true))
                .andExpect(jsonPath("$[0].instructions").value("Drink warm fluids"))
                .andExpect(jsonPath("$[0].followUpReason").value("Throat check"))   // the planned follow-up, not the booking
                .andExpect(jsonPath("$[0].followUpDate").value(TODAY.plusDays(2).toString()))
                .andExpect(jsonPath("$[0].notes").doesNotExist())
                .andExpect(jsonPath("$[0].examination").doesNotExist());
    }

    @Test
    void bookingForAnotherAdultNeedsTheirPin() throws Exception {
        Number erikPatient = JsonPath.read(mockMvc.perform(post("/api/room/guests/" + erik + "/clinic").header("Authorization", room))
                .andReturn().getResponse().getContentAsString(), "$.id");
        String nextDay = TODAY.plusDays(1).toString();
        String booking = "{\"date\":\"" + nextDay + "\",\"time\":\"09:00\",\"reason\":\"Check-up\"}";
        // Nora (verified) cannot book or send the intake form for Erik
        String noraToken = JsonPath.read(setUp(nora, "1977-12-01", "SE7712001", "1234").andReturn().getResponse().getContentAsString(), "$.token");
        mockMvc.perform(post("/api/appointments").header("Authorization", room).header("X-Patient-Id", erikPatient.toString())
                        .header("X-Identity-Token", noraToken).contentType(MediaType.APPLICATION_JSON).content(booking))
                .andExpect(status().isForbidden());
        // with Erik's own PIN it works
        String erikToken = JsonPath.read(setUp(erik, "1975-03-11", "SE7503112", "5678").andReturn().getResponse().getContentAsString(), "$.token");
        mockMvc.perform(post("/api/appointments").header("Authorization", room).header("X-Patient-Id", erikPatient.toString())
                        .header("X-Identity-Token", erikToken).contentType(MediaType.APPLICATION_JSON).content(booking))
                .andExpect(status().isCreated());
    }

    @Test
    void emergenciesDoNotNeedThePin() throws Exception {
        // reporting an emergency must never be blocked by a forgotten PIN
        Number patient = JsonPath.read(mockMvc.perform(post("/api/room/guests/" + nora + "/clinic").header("Authorization", room))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.id");
        mockMvc.perform(post("/api/emergencies").header("Authorization", room).header("X-Patient-Id", patient.toString())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"Breathing difficulty\",\"location\":\"Room 121\"}"))
                .andExpect(status().is2xxSuccessful());
    }
}
