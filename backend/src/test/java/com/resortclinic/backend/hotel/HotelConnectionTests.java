package com.resortclinic.backend.hotel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
import com.resortclinic.backend.auth.RoomCheckOutJob;
import com.resortclinic.backend.support.TestTokens;
import com.resortclinic.backend.user.UserRepository;

/**
 * The hotel opens and closes the room logins (owner: Menna); doctors and nurses cannot.
 * Room ID = hotel code + room (SR-214). The guest logs in with it and the password from the hotel.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestTokens.class)
@Transactional
class HotelConnectionTests {

    private static final LocalDate TODAY = LocalDate.now();

    @Autowired private MockMvc mockMvc;
    @Autowired private TestTokens tokens;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private UserRepository users;
    @Autowired private RoomCheckOutJob job;

    /** Ivan Petrov is in the demo data (Flyway V4): born 1974-07-02. */
    private static String ivan(String name) {
        return "{\"fullName\":\"%s\",\"passportNumber\":\"RU7401234\",\"dateOfBirth\":\"1974-07-02\",\"sex\":\"MALE\",\"nationality\":\"Russian\",\"phone\":\"+7 9123456677\",\"language\":\"ru\"}"
                .formatted(name);
    }

    private static String newGuest() {
        return "{\"fullName\":\"Lea Wagner\",\"passportNumber\":\"AT9001234\",\"dateOfBirth\":\"1990-04-12\",\"sex\":\"FEMALE\",\"nationality\":\"Austrian\","
                + "\"phone\":\"+43 6641234567\",\"language\":\"de\"}";
    }

    private ResultActions checkIn(String token, String room, String guest, LocalDate until, String password) throws Exception {
        String pw = password == null ? "" : ",\"password\":\"" + password + "\"";
        return mockMvc.perform(post("/api/hotel/check-in").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"roomId\":\"%s\",\"guest\":%s,\"arrivalDate\":\"%s\",\"departureDate\":\"%s\"%s}"
                        .formatted(room, guest, TODAY, until, pw)));
    }

    private ResultActions checkIn(String room, String guest, LocalDate until, String password) throws Exception {
        return checkIn(tokens.hotel(), room, guest, until, password);
    }

    private ResultActions login(String room, String password) throws Exception {
        return mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"%s\",\"password\":\"%s\",\"role\":\"patient\"}".formatted(room, password)));
    }

    private String tokenOf(ResultActions login) throws Exception {
        return "Bearer " + JsonPath.read(login.andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.token");
    }

    @Test
    void theHotelAccountSignsIn() throws Exception {
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"hotel\",\"password\":\"1234\",\"role\":\"hotel\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.role").value("hotel"));
    }

    @Test
    void doctorsAndNursesCannotOpenOrCloseRoomLogins() throws Exception {
        Long ivanId = jdbc.queryForObject("SELECT id FROM patients WHERE full_name = 'Ivan Petrov'", Long.class);
        checkIn(tokens.nurse(), "CB-108", ivan("Ivan Petrov"), TODAY.plusDays(3), "abcd").andExpect(status().isForbidden());
        checkIn(tokens.doctor(), "CB-108", ivan("Ivan Petrov"), TODAY.plusDays(3), "abcd").andExpect(status().isForbidden());
        mockMvc.perform(post("/api/hotel/rooms/SR-214/check-out").header("Authorization", tokens.nurse()))
                .andExpect(status().isForbidden());
        // the old clinic endpoints are gone
        mockMvc.perform(post("/api/auth/room-accounts/CB-108/check-in").header("Authorization", tokens.nurse())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"patientId\":%d,\"checkOutDate\":\"%s\"}".formatted(ivanId, TODAY.plusDays(2))))
                .andExpect(status().is4xxClientError());
        mockMvc.perform(post("/api/auth/patient-accounts").header("Authorization", tokens.nurse())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"patientId\":" + ivanId + "}"))
                .andExpect(status().is4xxClientError());
        // the clinic does not see the hotel's rooms, stays or employees at all
        mockMvc.perform(get("/api/stays").header("Authorization", tokens.nurse())).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/hotel/employees").header("Authorization", tokens.doctor())).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/hotel/rooms").header("Authorization", tokens.nurse())).andExpect(status().isForbidden());
    }

    @Test
    void anEmptyRoomCannotLogIn() throws Exception {
        login("CB-108", "!").andExpect(status().isUnauthorized());
    }

    @Test
    void aRoomTheClinicDidNotKnowGetsItsAccount() throws Exception {
        assertThat(users.findByUsername("dr-305")).isEmpty();
        checkIn("dr-305", newGuest(), TODAY.plusDays(2), "abcd").andExpect(status().isOk())
                .andExpect(jsonPath("$.roomId").value("DR-305"));
        login("DR-305", "abcd").andExpect(status().isOk());
    }

    @Test
    void wrongRoomsAndDatesAreRefused() throws Exception {
        checkIn("XX-101", newGuest(), TODAY.plusDays(2), "abcd").andExpect(status().isBadRequest());
        checkIn("214", newGuest(), TODAY.plusDays(2), "abcd").andExpect(status().isBadRequest());
        checkIn("SR-220", newGuest(), TODAY.minusDays(1), "abcd").andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/hotel/check-in").header("Authorization", tokens.hotel()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roomId\":\"SR-220\",\"guest\":%s,\"arrivalDate\":\"%s\",\"departureDate\":\"%s\"}"
                                .formatted(newGuest(), TODAY.plusDays(1), TODAY.plusDays(5))))
                .andExpect(status().isBadRequest()); // arrival in the future
    }

    @Test
    void anOccupiedRoomAndADoubleCheckInAreRefused() throws Exception {
        checkIn("SR-214", ivan("Ivan Petrov"), TODAY.plusDays(3), "abcd").andExpect(status().isConflict()); // Anna is in SR-214
        checkIn("CB-108", ivan("Ivan Petrov"), TODAY.plusDays(3), "abcd").andExpect(status().isOk());
        checkIn("CB-119", ivan("Ivan Petrov"), TODAY.plusDays(3), "abcd").andExpect(status().isConflict()); // already in CB-108
    }

    @Test
    void checkOutEndsTheAccessAndFreesTheRoom() throws Exception {
        checkIn("CB-108", ivan("Ivan Petrov"), TODAY.plusDays(4), "sunny-sea").andExpect(status().isOk());
        String token = tokenOf(login("CB-108", "sunny-sea"));

        mockMvc.perform(post("/api/hotel/rooms/CB-108/check-out").header("Authorization", tokens.hotel()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.occupied").value(false));

        login("CB-108", "sunny-sea").andExpect(status().isUnauthorized());
        // a token from before the check-out (also a "keep me signed in" one) no longer works at all
        mockMvc.perform(get("/api/patients/me").header("Authorization", token)).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/room/guests").header("Authorization", token)).andExpect(status().isUnauthorized());
    }

    @Test
    void anExtendedStayKeepsTheLoginAndTheNightlyJobClosesItAfterTheDepartureDay() throws Exception {
        checkIn("DR-101", ivan("Ivan Petrov"), TODAY, "abcd").andExpect(status().isOk());
        mockMvc.perform(post("/api/hotel/rooms/DR-101/departure").header("Authorization", tokens.hotel())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"departureDate\":\"" + TODAY.plusDays(3) + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.checkOutDate").value(TODAY.plusDays(3).toString()));

        job.checkOutExpired(TODAY.plusDays(1));
        login("DR-101", "abcd").andExpect(status().isOk()); // extended: still staying

        job.checkOutExpired(TODAY.plusDays(4));
        assertThat(users.findByUsername("dr-101").orElseThrow().isActive()).isFalse();
        login("DR-101", "abcd").andExpect(status().isUnauthorized());
    }

    @Test
    void theHotelRegistersAnEmployeeWithAPhoneAccount() throws Exception {
        String sara = "{\"person\":{\"fullName\":\"Sara Hassan\",\"passportNumber\":\"EG9911201\",\"dateOfBirth\":\"1999-11-20\",\"sex\":\"FEMALE\","
                + "\"nationality\":\"Egyptian\",\"phone\":\"+20 1001234567\"},\"housing\":\"Staff housing\",\"room\":\"305\"}";
        String body = mockMvc.perform(post("/api/hotel/employees").header("Authorization", tokens.hotel())
                        .contentType(MediaType.APPLICATION_JSON).content(sara))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.username").value("+201001234567"))
                .andExpect(jsonPath("$.patientId").doesNotExist())      // the hotel makes no clinic record
                .andReturn().getResponse().getContentAsString();
        tokenOf(login("+201001234567", JsonPath.read(body, "$.temporaryPassword")));

        mockMvc.perform(post("/api/hotel/employees").header("Authorization", tokens.hotel())
                        .contentType(MediaType.APPLICATION_JSON).content(sara))
                .andExpect(status().isConflict());
    }

    @Test
    void eachReceptionOnlyWorksOnTheRoomsOfItsOwnHotel() throws Exception {
        String sunrise = tokens.bearer("sunrise", "Sunrise Resort reception", com.resortclinic.backend.user.Role.HOTEL);
        checkIn("CB-108", ivan("Ivan Petrov"), TODAY.plusDays(4), "sunny-sea").andExpect(status().isOk()); // central system
        String rooms = mockMvc.perform(get("/api/hotel/rooms").header("Authorization", sunrise))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(rooms).doesNotContain("CB-108").doesNotContain("Ivan Petrov");
        checkIn(sunrise, "CB-204", newGuest(), TODAY.plusDays(3), null).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/hotel/rooms/CB-108/check-out").header("Authorization", sunrise)).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/hotel/rooms/CB-108/password").header("Authorization", sunrise)).andExpect(status().isForbidden());
        checkIn(sunrise, "SR-330", newGuest(), TODAY.plusDays(3), "lea-pass").andExpect(status().isOk());
    }

    @Test
    void theReceptionGivesARoomANewTemporaryPassword() throws Exception {
        checkIn("CB-108", ivan("Ivan Petrov"), TODAY.plusDays(4), "sunny-sea").andExpect(status().isOk());
        String temporary = JsonPath.read(mockMvc.perform(post("/api/hotel/rooms/CB-108/password").header("Authorization", tokens.hotel()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.temporaryPassword");
        login("CB-108", "sunny-sea").andExpect(status().isUnauthorized());
        login("CB-108", temporary).andExpect(status().isOk()).andExpect(jsonPath("$.user.mustChangePassword").value(true));
    }

    /** Doctor's feedback (Dec 2026): a check-in is the hotel's business only – no clinic record is made, read or reported. */
    @Test
    void aCheckInNeverTouchesTheClinic() throws Exception {
        long patients = jdbc.queryForObject("SELECT COUNT(*) FROM patients", Long.class);
        String answer = checkIn("CB-108", ivan("Ivan Petrov"), TODAY.plusDays(4), null) // the clinic already has an Ivan Petrov
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.guestName").value("Ivan Petrov"))
                .andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<String>read(answer, "$.temporaryPassword")).matches("\\d{6}");
        assertThat(answer).doesNotContainIgnoringCase("clinic").doesNotContainIgnoringCase("patient").doesNotContain("pin");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM patients", Long.class)).isEqualTo(patients);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM patient_stays WHERE room = 'CB-108' AND ended_at IS NULL", Long.class)).isZero();
        String rooms = mockMvc.perform(get("/api/hotel/rooms").header("Authorization", tokens.hotel())).andReturn().getResponse().getContentAsString();
        assertThat(rooms).doesNotContainIgnoringCase("patientId").doesNotContainIgnoringCase("clinic");
    }
}
