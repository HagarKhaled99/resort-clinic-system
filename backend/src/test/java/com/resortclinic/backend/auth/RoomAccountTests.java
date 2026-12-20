package com.resortclinic.backend.auth;

import static org.assertj.core.api.Assertions.assertThat;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;
import com.resortclinic.backend.support.TestTokens;
import com.resortclinic.backend.user.UserRepository;

/** Room-based guest login: permanent room ID, password set at check-in, reset at check-out. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestTokens.class)
@Transactional
class RoomAccountTests {

    @Autowired private MockMvc mockMvc;
    @Autowired private TestTokens tokens;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private UserRepository users;
    @Autowired private RoomCheckOutJob job;

    private Long ivan;

    @BeforeEach
    void ids() {
        ivan = jdbc.queryForObject("SELECT id FROM patients WHERE full_name = 'Ivan Petrov'", Long.class);
    }

    private ResultActions checkIn(String room, Long patientId, String password, LocalDate until) throws Exception {
        String pw = password == null ? "" : ",\"password\":\"" + password + "\"";
        return mockMvc.perform(post("/api/auth/room-accounts/" + room + "/check-in").header("Authorization", tokens.nurse())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"patientId\":" + patientId + pw + ",\"checkOutDate\":\"" + until + "\"}"));
    }

    private ResultActions login(String room, String password) throws Exception {
        return mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"%s\",\"password\":\"%s\",\"role\":\"patient\"}".formatted(room, password)));
    }

    @Test
    void anEmptyRoomCannotLogIn() throws Exception {
        login("CB-108", "!").andExpect(status().isUnauthorized());
    }

    @Test
    void checkInLinksTheGuestAndTheGuestLogsInWithTheRoomId() throws Exception {
        checkIn("CB-108", ivan, "sunny-sea", LocalDate.now().plusDays(4))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roomId").value("CB-108"))
                .andExpect(jsonPath("$.temporaryPassword").doesNotExist());

        String body = login("CB-108", "sunny-sea").andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String token = "Bearer " + JsonPath.read(body, "$.token");
        mockMvc.perform(get("/api/patients/me").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Ivan Petrov"));
    }

    @Test
    void withoutAPasswordTheClinicGeneratesATemporaryOne() throws Exception {
        String body = checkIn("CB-119", ivan, null, LocalDate.now().plusDays(2))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String temporary = JsonPath.read(body, "$.temporaryPassword");
        assertThat(temporary).matches("\\d{6}");
        login("cb-119", temporary).andExpect(status().isOk());
    }

    @Test
    void checkOutEndsTheAccessAndResetsTheGuestToNull() throws Exception {
        checkIn("CB-108", ivan, "sunny-sea", LocalDate.now().plusDays(4)).andExpect(status().isOk());
        String token = "Bearer " + JsonPath.read(login("CB-108", "sunny-sea").andReturn().getResponse().getContentAsString(), "$.token");

        mockMvc.perform(post("/api/auth/room-accounts/CB-108/check-out").header("Authorization", tokens.nurse()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.occupied").value(false));

        assertThat(users.findByUsername("cb-108").orElseThrow().getPatientId()).isNull();
        login("CB-108", "sunny-sea").andExpect(status().isUnauthorized());
        // a token from before the check-out no longer reaches the guest's data
        mockMvc.perform(get("/api/patients/me").header("Authorization", token)).andExpect(status().isForbidden());
    }

    @Test
    void anOccupiedRoomAndADoubleCheckInAreRefused() throws Exception {
        checkIn("SR-214", ivan, "abcd", LocalDate.now().plusDays(3)).andExpect(status().isConflict()); // Anna is in SR-214
        checkIn("CB-108", ivan, "abcd", LocalDate.now().plusDays(3)).andExpect(status().isOk());
        checkIn("CB-119", ivan, "abcd", LocalDate.now().plusDays(3)).andExpect(status().isConflict()); // Ivan already in CB-108
    }

    @Test
    void afterTheDepartureDayTheRoomIsCheckedOutAutomatically() throws Exception {
        checkIn("DR-101", ivan, "abcd", LocalDate.now()).andExpect(status().isOk());
        login("DR-101", "abcd").andExpect(status().isOk()); // still the departure day

        int done = job.checkOutExpired(LocalDate.now().plusDays(1));
        assertThat(done).isGreaterThanOrEqualTo(1);
        assertThat(users.findByUsername("dr-101").orElseThrow().isActive()).isFalse();
        login("DR-101", "abcd").andExpect(status().isUnauthorized());
    }

    @Test
    void theNurseSeesWhichRoomsAreOccupied() throws Exception {
        mockMvc.perform(get("/api/auth/room-accounts").header("Authorization", tokens.nurse()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.roomId == 'SR-214')].occupied").value(true))
                .andExpect(jsonPath("$[?(@.roomId == 'CB-108')].occupied").value(false));
    }
}
