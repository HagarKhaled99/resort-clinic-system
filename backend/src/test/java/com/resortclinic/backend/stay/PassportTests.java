package com.resortclinic.backend.stay;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;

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

/** The passport / ID number is required at check-in and in the patient form, and saved (user feedback, Dec 2026; V21). */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestTokens.class)
@Transactional
class PassportTests {

    private static final LocalDate TODAY = LocalDate.now();

    @Autowired private MockMvc mockMvc;
    @Autowired private TestTokens tokens;

    private static String person(String name, String passport) {
        String field = passport == null ? "" : ",\"passportNumber\":\"" + passport + "\"";
        return "{\"fullName\":\"" + name + "\",\"dateOfBirth\":\"1987-05-03\",\"sex\":\"FEMALE\",\"nationality\":\"Saudi\","
                + "\"phone\":\"+966 512345678\"" + field + "}";
    }

    private ResultActions checkIn(String room, String guest, String companions) throws Exception {
        return mockMvc.perform(post("/api/hotel/check-in").header("Authorization", tokens.hotel())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"roomId\":\"" + room + "\",\"arrivalDate\":\"" + TODAY + "\",\"departureDate\":\"" + TODAY.plusDays(5)
                        + "\",\"password\":\"abcd\",\"guest\":" + guest + ",\"companions\":[" + companions + "]}"));
    }

    @Test
    void theHotelCannotCheckAnybodyInWithoutAPassportNumber() throws Exception {
        checkIn("DR-401", person("Noura Saleh", null), "").andExpect(status().isBadRequest());
        checkIn("DR-401", person("Noura Saleh", "AB12"), "").andExpect(status().isBadRequest()); // too short
        // a companion without a passport is refused too
        checkIn("DR-401", person("Noura Saleh", "K1234567"), person("Hind Saleh", null)).andExpect(status().isBadRequest());
        // the same passport for two people
        checkIn("DR-401", person("Noura Saleh", "K1234567"), person("Hind Saleh", "k 123-4567"))
                .andExpect(status().isBadRequest())
                .andExpect(status().reason("The passport / ID number K1234567 is entered twice."));
    }

    @Test
    void namesakesWithDifferentPassportsCanStayAtTheSameTime() throws Exception {
        checkIn("DR-401", person("Noura Saleh", "K1234567"), "").andExpect(status().isOk());
        // same name and birth date, another verified passport: another person
        checkIn("DR-402", person("Noura Saleh", "K7654321"), "").andExpect(status().isOk());
        // the same passport is still the same person
        checkIn("DR-403", person("Noura Saleh", "K1234567"), "").andExpect(status().isConflict())
                .andExpect(status().reason("Noura Saleh is already checked in to room DR-401."));
        // without a passport to tell them apart, a namesake is not let in twice
        String noPassport = person("Noura Saleh", null).replace("}", ",\"noPassportReason\":\"Passport lost\"}");
        checkIn("DR-403", noPassport, "").andExpect(status().isConflict());
    }

    @Test
    void theClinicPatientFormNeedsThePassportToo() throws Exception {
        String without = "{\"fullName\":\"Karim Adel\",\"dateOfBirth\":\"1985-03-02\",\"sex\":\"MALE\",\"nationality\":\"Egyptian\","
                + "\"patientType\":\"NON_GUEST\",\"placeOfStay\":\"Blue Lagoon Apartments\"}";
        mockMvc.perform(post("/api/patients").header("Authorization", tokens.nurse())
                        .contentType(MediaType.APPLICATION_JSON).content(without))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/patients").header("Authorization", tokens.nurse())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(without.replace("}", ",\"passportNumber\":\"29801011234567\"}")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.passportNumber").value("29801011234567")); // an Egyptian national ID works
    }

    // ---------- the no-passport exception (feedback Dec 2026; V22) ----------

    private static String withoutPassport(String name, String dateOfBirth, String phone, String reason) {
        return "{\"fullName\":\"" + name + "\",\"dateOfBirth\":\"" + dateOfBirth + "\",\"sex\":\"MALE\",\"nationality\":\"Saudi\""
                + (phone == null ? "" : ",\"phone\":\"" + phone + "\"")
                + (reason == null ? "" : ",\"noPassportReason\":\"" + reason + "\"") + "}";
    }

    @Test
    void aPersonWithoutPassportIsCheckedInWithAReasonAndAPhoneNumber() throws Exception {
        // reason without phone, or phone without reason: refused
        checkIn("DR-403", person("Noura Saleh", "K1234567"), withoutPassport("Fahad Saleh", "2023-02-01", null, "Baby on the mother's passport"))
                .andExpect(status().isBadRequest());
        checkIn("DR-403", person("Noura Saleh", "K1234567"), withoutPassport("Fahad Saleh", "2023-02-01", "+966 512345678", null))
                .andExpect(status().isBadRequest());
        // two children without passports in one room are not "the same passport twice"
        checkIn("DR-403", person("Noura Saleh", "K1234567"),
                withoutPassport("Fahad Saleh", "2023-02-01", "+966 512345678", "Baby on the mother's passport") + ","
                        + withoutPassport("Omar Saleh", "2020-06-01", "+966 512345678", "On the mother's passport"))
                .andExpect(status().isOk());

        // the clinic learns the name and the room only – no passport, no reason, no date of birth
        String guests = mockMvc.perform(get("/api/rooms/DR-403/guests").header("Authorization", tokens.nurse()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        org.assertj.core.api.Assertions.assertThat(guests).contains("Fahad Saleh").doesNotContain("passport")
                .doesNotContain("K1234567").doesNotContain("2023-02-01").doesNotContain("+966");
    }

    @Test
    void theClinicFormAcceptsTheExceptionWithAReasonAndAPhone() throws Exception {
        String base = "{\"fullName\":\"Karim Adel\",\"dateOfBirth\":\"1985-03-02\",\"sex\":\"MALE\",\"nationality\":\"Egyptian\","
                + "\"patientType\":\"NON_GUEST\",\"placeOfStay\":\"Blue Lagoon Apartments\",\"noPassportReason\":\"Passport lost\"";
        mockMvc.perform(post("/api/patients").header("Authorization", tokens.nurse())
                        .contentType(MediaType.APPLICATION_JSON).content(base + "}"))
                .andExpect(status().isBadRequest()); // no phone
        mockMvc.perform(post("/api/patients").header("Authorization", tokens.nurse())
                        .contentType(MediaType.APPLICATION_JSON).content(base + ",\"phone\":\"+20 1001234567\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.noPassportReason").value("Passport lost"));
    }
}
