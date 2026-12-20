package com.resortclinic.backend.stay;

import static org.assertj.core.api.Assertions.assertThat;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;
import com.resortclinic.backend.support.TestTokens;

/**
 * Several guests per room (user feedback, Dec 2026; Flyway V20). A family shares one room login: the hotel registers
 * everybody, children get their parent as guardian, and the clinic sees a guest only once they use the clinic.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestTokens.class)
@Transactional
class RoomGuestsTests {

    private static final LocalDate TODAY = LocalDate.now();
    private static final String MOTHER = """
            {"fullName":"Sofia Bianchi","passportNumber":"IT8805031","dateOfBirth":"1988-05-03","sex":"FEMALE","nationality":"Italian","phone":"+39 3471234567","language":"it"}""";
    private static final String FATHER = """
            {"fullName":"Marco Bianchi","passportNumber":"IT8601201","dateOfBirth":"1986-01-20","sex":"MALE","nationality":"Italian","language":"it"}""";
    private static final String CHILD = """
            {"fullName":"Giulia Bianchi","passportNumber":"IT1907001","dateOfBirth":"%s","sex":"FEMALE","nationality":"Italian"}""".formatted(TODAY.minusYears(7));

    @Autowired private MockMvc mockMvc;
    @Autowired private jakarta.persistence.EntityManager setupEm;
    @Autowired private TestTokens tokens;
    @Autowired private JdbcTemplate jdbc;

    private ResultActions checkIn(String main, String companions) throws Exception {
        return mockMvc.perform(post("/api/hotel/check-in").header("Authorization", tokens.hotel()).contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"roomId":"SR-121","arrivalDate":"%s","departureDate":"%s","password":"family","guest":%s,"companions":[%s]}"""
                        .formatted(TODAY, TODAY.plusDays(6), main, companions)));
    }

    private String roomToken() throws Exception {
        String body = mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"SR-121\",\"password\":\"family\",\"role\":\"patient\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.roomId").value("SR-121")) // the app loads the people of this room
                .andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(body, "$.token");
    }

    private String guests(String token) throws Exception {
        return mockMvc.perform(get("/api/room/guests").header("Authorization", token))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    /** G2: this person sets their own PIN and gets the identity token the portal READS with. */
    private String identity(String token, Number stayId, String dateOfBirth, String document) throws Exception {
        com.resortclinic.backend.SetupCodes.give(jdbc, setupEm, stayId);
        String body = mockMvc.perform(post("/api/room/guests/" + stayId + "/identity/setup").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"setupCode\":\"DEMO2468\",\"dateOfBirth\":\"%s\",\"document\":\"%s\",\"pin\":\"2719\"}".formatted(dateOfBirth, document)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.token");
    }

    private static Number stayOf(String guests, String name) {
        return JsonPath.<java.util.List<Number>>read(guests, "$[?(@.name == '" + name + "')].stayId").get(0);
    }

    @Test
    void theHotelChecksInTheWholeFamilyAndTheChildGetsHerMotherAsGuardian() throws Exception {
        long patientsBefore = jdbc.queryForObject("SELECT COUNT(*) FROM patients", Long.class);
        checkIn(MOTHER, FATHER + "," + CHILD).andExpect(status().isOk())
                .andExpect(jsonPath("$.guestName").value("Sofia Bianchi"))
                .andExpect(jsonPath("$.guests.length()").value(3))
                .andExpect(jsonPath("$.knownToClinic").isEmpty());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM patients", Long.class)).isEqualTo(patientsBefore);

        String guests = guests(roomToken());
        assertThat(JsonPath.<String>read(guests, "$[0].name")).isEqualTo("Sofia Bianchi"); // the main guest first
        assertThat(JsonPath.<java.util.List<Boolean>>read(guests, "$[?(@.name == 'Giulia Bianchi')].child")).containsExactly(true);
        assertThat(JsonPath.<java.util.List<String>>read(guests, "$[?(@.name == 'Giulia Bianchi')].guardianName"))
                .containsExactly("Sofia Bianchi");
        assertThat(JsonPath.<java.util.List<Boolean>>read(guests, "$[?(@.name == 'Marco Bianchi')].child")).containsExactly(false);

        // the hotel sees the names; the clinic sees an occupied room but not the guests who have not come to it
        mockMvc.perform(get("/api/hotel/rooms").header("Authorization", tokens.hotel()))
                .andExpect(jsonPath("$[?(@.roomId == 'SR-121')].guestCount").value(3))
                .andExpect(jsonPath("$[?(@.roomId == 'SR-121')].guests[*].name").value(
                        org.hamcrest.Matchers.containsInAnyOrder("Sofia Bianchi", "Marco Bianchi", "Giulia Bianchi")));
        String clinicRooms = mockMvc.perform(get("/api/auth/room-accounts").header("Authorization", tokens.nurse()))
                .andExpect(jsonPath("$[?(@.roomId == 'SR-121')].occupied").value(true))
                .andReturn().getResponse().getContentAsString();
        assertThat(clinicRooms).doesNotContain("Bianchi");
    }

    @Test
    void aChildCannotBeTheMainGuestAndNobodyIsEnteredTwice() throws Exception {
        checkIn(CHILD.replace("\"nationality\"", "\"phone\":\"+39 3471234567\",\"nationality\""), MOTHER)
                .andExpect(status().isBadRequest());
        checkIn(MOTHER, FATHER + "," + FATHER).andExpect(status().isBadRequest());
    }

    @Test
    void theMotherBooksForHerDaughterWhoBecomesAPatientOnlyThen() throws Exception {
        checkIn(MOTHER, FATHER + "," + CHILD).andExpect(status().isOk());
        String token = roomToken();
        Number giulia = stayOf(guests(token), "Giulia Bianchi");

        // several people share the room: a booking must say for whom
        String booking = "{\"date\":\"%s\",\"time\":\"18:30\",\"reason\":\"Ear ache since last night\"}".formatted(TODAY.plusDays(1));
        mockMvc.perform(post("/api/appointments").header("Authorization", token).contentType(MediaType.APPLICATION_JSON).content(booking))
                .andExpect(status().isBadRequest());

        String patient = mockMvc.perform(post("/api/room/guests/" + giulia + "/clinic").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Giulia Bianchi"))
                .andExpect(jsonPath("$.phone").value("+39 3471234567")) // reached through her mother
                .andExpect(jsonPath("$.placeOfStay").value("Sunrise Resort"))
                .andReturn().getResponse().getContentAsString();
        Number giuliaPatient = JsonPath.read(patient, "$.id");

        mockMvc.perform(post("/api/appointments").header("Authorization", token).header("X-Patient-Id", giuliaPatient.toString())
                        .contentType(MediaType.APPLICATION_JSON).content(booking))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.patientId").value(giuliaPatient.longValue()));
        // G2: reading needs the reader's own PIN – without it the shared room login shows nothing
        mockMvc.perform(get("/api/appointments/mine").header("Authorization", token)).andExpect(jsonPath("$").isEmpty());
        String guests = guests(token);
        String sofia = identity(token, stayOf(guests, "Sofia Bianchi"), "1988-05-03", "IT8805031");
        mockMvc.perform(get("/api/appointments/mine").header("Authorization", token).header("X-Identity-Token", sofia))
                .andExpect(jsonPath("$[0].patientId").value(giuliaPatient.longValue())); // her daughter's booking
        mockMvc.perform(get("/api/patients/mine").header("Authorization", token).header("X-Identity-Token", sofia))
                .andExpect(jsonPath("$.length()").value(2)) // herself and the child she is the guardian of
                .andExpect(jsonPath("$[?(@.fullName == 'Giulia Bianchi')]").isNotEmpty());

        // the father is another adult: with his own PIN he sees only himself – not his wife, and not the child she guards
        String marco = identity(token, stayOf(guests, "Marco Bianchi"), "1986-01-20", "IT8601201");
        mockMvc.perform(get("/api/patients/mine").header("Authorization", token).header("X-Identity-Token", marco))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].fullName").value("Marco Bianchi"));
        mockMvc.perform(get("/api/appointments/mine").header("Authorization", token).header("X-Identity-Token", marco))
                .andExpect(jsonPath("$").isEmpty());

        // an identity token is never a login token
        mockMvc.perform(get("/api/room/guests").header("Authorization", "Bearer " + sofia)).andExpect(status().is4xxClientError());

        // a patient who is not in this room cannot be chosen
        Long anna = jdbc.queryForObject("SELECT id FROM patients WHERE full_name = 'Anna Müller'", Long.class);
        mockMvc.perform(post("/api/appointments").header("Authorization", token).header("X-Patient-Id", anna.toString())
                        .contentType(MediaType.APPLICATION_JSON).content(booking))
                .andExpect(status().isForbidden());
    }

    @Test
    void anEmergencyFromASharedRoomIsNeverRefused() throws Exception {
        checkIn(MOTHER, FATHER).andExpect(status().isOk());
        mockMvc.perform(post("/api/emergencies").header("Authorization", roomToken()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"Breathing difficulty\",\"location\":\"Room SR-121\",\"phone\":\"+39 3471234567\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.reportedBy").value("Sofia Bianchi"));
    }

    @Test
    void theNurseRegistersAWalkInFromTheRoom() throws Exception {
        checkIn(MOTHER, FATHER + "," + CHILD).andExpect(status().isOk());
        String guests = mockMvc.perform(get("/api/rooms/sr 121/guests").header("Authorization", tokens.nurse()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        mockMvc.perform(post("/api/rooms/SR-121/guests/" + stayOf(guests, "Marco Bianchi") + "/clinic").header("Authorization", tokens.nurse()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Marco Bianchi"))
                .andExpect(jsonPath("$.room").value("121"));
        mockMvc.perform(get("/api/patients").param("q", "Bianchi").header("Authorization", tokens.nurse()))
                .andExpect(jsonPath("$.length()").value(1));
        // the hotel's guests are not the clinic's business otherwise
        mockMvc.perform(get("/api/rooms/SR-121/guests").header("Authorization", tokens.hotel())).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/rooms/SR-999/guests").header("Authorization", tokens.nurse())).andExpect(status().isNotFound());
    }

    @Test
    void checkOutClosesTheStayOfEverybodyInTheRoom() throws Exception {
        checkIn(MOTHER, FATHER + "," + CHILD).andExpect(status().isOk());
        mockMvc.perform(post("/api/hotel/rooms/SR-121/check-out").header("Authorization", tokens.hotel())).andExpect(status().isOk());
        mockMvc.perform(get("/api/stays?status=checked-out").header("Authorization", tokens.hotel()))
                .andExpect(jsonPath("$[?(@.room == 'SR-121')].guestName").value(
                        org.hamcrest.Matchers.containsInAnyOrder("Sofia Bianchi", "Marco Bianchi", "Giulia Bianchi")));
    }

    @Test
    void anyAdultWithThePhoneGivenToTheHotelCanAskForANewPassword() throws Exception {
        checkIn(MOTHER, FATHER + "," + CHILD).andExpect(status().isOk());
        mockMvc.perform(post("/api/auth/password-reset-requests").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"Marco Bianchi\",\"phone\":\"+39 347 123 4567\",\"checkInDate\":\"%s\"}".formatted(TODAY)))
                .andExpect(status().isAccepted()); // by his own name; the room's phone matches
        mockMvc.perform(post("/api/auth/password-reset-requests").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"SR-121\",\"phone\":\"+39 3000000000\",\"checkInDate\":\"%s\"}".formatted(TODAY)))
                .andExpect(status().isBadRequest());
    }
}
