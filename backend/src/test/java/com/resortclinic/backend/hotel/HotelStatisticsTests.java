package com.resortclinic.backend.hotel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.YearMonth;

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

/** The hotel's own month from its own data – no clinic figure in it (doctor's feedback Dec 2026). */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestTokens.class)
@Transactional
class HotelStatisticsTests {

    private static final YearMonth MONTH = YearMonth.of(2031, 3); // no other data in this month

    @Autowired private MockMvc mockMvc;
    @Autowired private TestTokens tokens;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private HotelStatistics statistics;

    @BeforeEach
    void stays() {
        stay("SR-902", "Sunrise Resort", "German", "2031-03-01", "2031-03-05");
        stay("SR-902", "Sunrise Resort", "German", "2031-03-01", "2031-03-05");   // a family: 2 guests, 4 room nights
        stay("SR-901", "Sunrise Resort", "Italian", "2031-02-27", "2031-03-03");  // 2 of the nights are in March
        stay("CB-903", "Coral Bay Hotel", "Polish", "2031-03-30", "2031-04-02");  // 2 nights in March
    }

    private void stay(String room, String hotel, String nationality, String from, String to) {
        jdbc.update("INSERT INTO hotel.guest_stays (guest_ref, full_name, date_of_birth, sex, nationality, room, hotel, arrival_date, planned_departure)"
                + " VALUES (?, 'Test Guest', DATE '1980-01-01', 'MALE', ?, ?, ?, CAST(? AS DATE), CAST(? AS DATE))",
                java.util.UUID.randomUUID().toString(), nationality, room, hotel, from, to);
    }

    @Test
    void guestsArrivalsAndNightsAreCounted() {
        HotelStatistics.Report r = statistics.report(MONTH, null);
        assertThat(r.guests()).isEqualTo(4);
        assertThat(r.arrivals()).isEqualTo(3);
        assertThat(r.departures()).isEqualTo(3);
        assertThat(r.roomNights()).isEqualTo(4 + 2 + 2);
        assertThat(r.byNationality().get(0)).isEqualTo(new HotelStatistics.Group("German", 2));
        assertThat(r.guestsPerDay().get(0).count()).isEqualTo(3); // 1 March: the family and the guest in SR-901
    }

    @Test
    void aReceptionSeesOnlyItsOwnHotelAndNobodySeesClinicFigures() throws Exception {
        String body = mockMvc.perform(get("/api/hotel/statistics").param("month", MONTH.toString())
                        .header("Authorization", tokens.bearer("coralbay", "Coral Bay Hotel reception", Role.HOTEL)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.guests").value(1))
                .andExpect(jsonPath("$.rooms[0].room").value("CB-903"))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("Test Guest").doesNotContainIgnoringCase("visit").doesNotContainIgnoringCase("emergenc")
                .doesNotContainIgnoringCase("followUp").doesNotContainIgnoringCase("medicine").doesNotContainIgnoringCase("diagnos");
        mockMvc.perform(get("/api/hotel/statistics").header("Authorization", tokens.nurse())).andExpect(status().isForbidden());
        for (String clinic : new String[] {"/api/statistics/monthly", "/api/statistics/rooms", "/api/follow-ups", "/api/patients",
                "/api/encounters", "/api/emergencies"}) {
            mockMvc.perform(get(clinic).header("Authorization", tokens.hotel())).andExpect(status().is4xxClientError());
        }
    }
}
