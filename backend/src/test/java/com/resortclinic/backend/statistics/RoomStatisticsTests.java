package com.resortclinic.backend.statistics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.YearMonth;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import com.resortclinic.backend.support.TestTokens;
import com.resortclinic.backend.user.Role;

/** Figures per hotel room: each visit / emergency / appointment counts for the room the guest was in that day. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestTokens.class)
@Transactional
class RoomStatisticsTests {

    private static final YearMonth MONTH = YearMonth.of(2031, 3); // no demo data in this month

    @Autowired private MockMvc mockMvc;
    @Autowired private TestTokens tokens;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private RoomStatistics statistics;

    private long anna;
    private long hans;

    @BeforeEach
    void twoRoomsAndAGuestWhoMoved() {
        anna = jdbc.queryForObject("SELECT id FROM patients WHERE full_name = 'Anna Müller'", Long.class);
        hans = jdbc.queryForObject("SELECT MIN(id) FROM patients WHERE id <> ?", Long.class, anna);
        // Anna: SR-901 from 1 to 10 March, then SR-902 from 10 to 20 March; Hans: SR-902 the whole month
        stay(anna, "SR-901", "Sunrise Resort", "2031-03-01", "2031-03-09");
        stay(anna, "SR-902", "Sunrise Resort", "2031-03-10", "2031-03-20");
        stay(hans, "SR-902", "Sunrise Resort", "2031-03-01", "2031-03-31");
        stay(anna, "SR-899", "Sunrise Resort", "2031-01-01", "2031-01-10");           // another month: not counted

        visit(anna, "2031-03-03 10:00:00");   // in SR-901
        visit(anna, "2031-03-15 18:30:00");   // in SR-902
        visit(hans, "2031-03-16 09:00:00");   // in SR-902
        jdbc.update("INSERT INTO emergency_alerts (type, location, reporter_role, reporter_patient_id, created_at)"
                + " VALUES ('Fall', 'pool', 'PATIENT', ?, TIMESTAMP '2031-03-12 20:00:00')", anna);  // in SR-902
        jdbc.update("INSERT INTO follow_ups (patient_id, source, appointment_date, appointment_time, reason, status)"
                + " VALUES (?, 'STAFF', DATE '2031-03-05', TIME '10:00:00', 'x', 'MISSED')", anna);  // in SR-901
    }

    private void stay(long patient, String room, String hotel, String from, String to) {
        jdbc.update("INSERT INTO patient_stays (guest_ref, patient_id, room, hotel, arrival_date, planned_departure, ended_at)"
                + " VALUES (?, ?, ?, ?, CAST(? AS DATE), CAST(? AS DATE), CAST(? AS TIMESTAMP))",
                java.util.UUID.randomUUID().toString(), patient, room, hotel, from, to, to + " 10:00:00");
    }

    private void visit(long patient, String at) {
        long doctor = jdbc.queryForObject("SELECT id FROM users WHERE username = 'doctor'", Long.class);
        long classification = jdbc.queryForObject("SELECT MIN(id) FROM classifications", Long.class);
        jdbc.update("INSERT INTO encounters (patient_id, doctor_id, classification_id, visit_datetime, complaint, diagnosis)"
                + " VALUES (?, ?, ?, CAST(? AS TIMESTAMP), 'x', 'secret diagnosis')", patient, doctor, classification, at);
    }

    @Test
    void everythingCountsForTheRoomTheGuestWasInThatDay() {
        List<RoomStatistics.Room> rooms = statistics.rooms(MONTH);

        assertThat(rooms).extracting(RoomStatistics.Room::room).containsExactly("SR-902", "SR-901");
        RoomStatistics.Room sr902 = rooms.get(0);
        assertThat(sr902.clinicPatients()).isEqualTo(2);
        assertThat(sr902.visits()).isEqualTo(2);
        assertThat(sr902.emergencies()).isEqualTo(1);
        RoomStatistics.Room sr901 = rooms.get(1);
        assertThat(sr901.visits()).isEqualTo(1);
        assertThat(sr901.appointments()).isEqualTo(1);
        assertThat(sr901.missed()).isEqualTo(1);
    }

    @Test
    void theDoctorAndTheHotelSeeThemAndOnlyCounts() throws Exception {
        String doctor = mockMvc.perform(get("/api/statistics/rooms").param("month", "2031-03")
                        .header("Authorization", tokens.doctor()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].room").value("SR-902"))
                .andExpect(jsonPath("$[0].clinicPatients").value(2))
                .andReturn().getResponse().getContentAsString();
        assertThat(doctor).doesNotContain("secret diagnosis").doesNotContain("Anna");
        mockMvc.perform(get("/api/statistics/rooms").header("Authorization", tokens.nurse())).andExpect(status().isForbidden());
        // the hotel's central account: the same figures, without the appointments (Dec 29, 2026)
        mockMvc.perform(get("/api/statistics/rooms").param("month", "2031-03").header("Authorization", tokens.hotel()))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].visits").value(2)).andExpect(jsonPath("$[0].emergencies").value(1))
                .andExpect(jsonPath("$[1].appointments").doesNotExist()).andExpect(jsonPath("$[1].missed").doesNotExist());
    }

    @Test
    void aReceptionSeesOnlyTheRoomsOfItsOwnHotel() throws Exception {
        stay(hans, "CB-903", "Coral Bay Hotel", "2031-03-01", "2031-03-02");
        mockMvc.perform(get("/api/statistics/rooms").param("month", "2031-03")
                        .header("Authorization", tokens.bearer("coralbay", "Coral Bay Hotel reception", Role.HOTEL)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].room").value("CB-903"));
    }

    @Test
    void theHotelSeesTheMonthlyReportToo() throws Exception {
        String body = mockMvc.perform(get("/api/statistics/monthly").param("month", "2031-03").header("Authorization", tokens.hotel()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalCases").value(3)).andExpect(jsonPath("$.emergencies").value(1))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("secret diagnosis").doesNotContain("Anna");
    }
}
