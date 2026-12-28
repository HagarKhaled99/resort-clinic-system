package com.resortclinic.backend.dss;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.transaction.annotation.Transactional;

/**
 * Possible-cluster detection (SUR rules). Experimental thresholds: >= 3 episodes in 7 days and >= 2 x the baseline of the
 * previous 4 weeks, from >= 2 households; >= 2 rooms within 72 h; household clusters; zero baseline; 14-day dedupe that
 * re-alerts when cases rise; and no signal at all from rules that are not approved.
 */
@SpringBootTest
@Transactional
class SurveillanceTests {

    private static final String HOTEL = "Coral Bay Hotel";
    private static final LocalDate TODAY = LocalDate.now();

    @Autowired private SurveillanceService surveillance;
    @Autowired private DssKnowledgeBase knowledgeBase;
    @Autowired private JdbcTemplate jdbc;

    private Long doctor;
    private int people;

    @BeforeEach
    void history() {
        doctor = jdbc.queryForObject("SELECT id FROM users WHERE role = 'DOCTOR' ORDER BY id LIMIT 1", Long.class);
        // one unrelated visit 40 days ago: there are 4 complete baseline weeks of data
        visit(guest("CB-001", TODAY.minusDays(45), TODAY.minusDays(35)), "Cardiac", TODAY.minusDays(40));
    }

    private void approve(String... codes) {
        for (String code : codes) knowledgeBase.approve(code, knowledgeBase.rule(code).version(), null, "test review");
    }

    /** A hotel guest staying in {@code room} of Coral Bay Hotel. */
    private long guest(String room, LocalDate from, LocalDate to) {
        GeneratedKeyHolder key = new GeneratedKeyHolder();
        jdbc.update(c -> {
            var ps = c.prepareStatement("INSERT INTO patients (full_name, date_of_birth, sex, nationality, patient_type) "
                    + "VALUES (?, DATE '1980-01-01', 'MALE', 'German', 'GUEST')", new String[] {"id"});
            ps.setString(1, "Surveillance guest " + (++people));
            return ps;
        }, key);
        long id = key.getKey().longValue();
        jdbc.update("INSERT INTO patient_stays (guest_ref, patient_id, room, hotel, arrival_date, planned_departure) VALUES (?, ?, ?, ?, ?, ?)",
                java.util.UUID.randomUUID().toString(), id, room, HOTEL, from, to);
        return id;
    }

    private void visit(long patient, String classification, LocalDate day) {
        Long c = jdbc.queryForObject("SELECT id FROM classifications WHERE name = ?", Long.class, classification);
        jdbc.update("INSERT INTO encounters (patient_id, doctor_id, classification_id, visit_datetime, complaint, diagnosis) "
                + "VALUES (?, ?, ?, ?, 'test', 'test')", patient, doctor, c, day.atTime(10, 0));
    }

    private void gastroInRooms(String... rooms) {
        int i = 0;
        for (String room : rooms) {
            visit(guest(room, TODAY.minusDays(10), TODAY.plusDays(5)), "Gastrointestinal", TODAY.minusDays(2).plusDays(i++ % 2));
        }
    }

    private static List<String> rules(SurveillanceService.Result r) {
        return r.signals().stream().map(s -> s.alert().ruleCode()).toList();
    }

    @Test
    void threeCasesFromDifferentRoomsWithNoneInTheBaselineAreAPossibleCluster() {
        approve("SUR-05", "SUR-06");
        gastroInRooms("CB-101", "CB-102", "CB-103");
        SurveillanceService.Result r = surveillance.evaluate(TODAY);
        assertThat(r.enoughHistory()).isTrue();
        assertThat(rules(r)).contains("SUR-05", "SUR-06");
        SurveillanceService.Signal cluster = r.signals().stream().filter(s -> s.alert().ruleCode().equals("SUR-05")).findFirst().orElseThrow();
        assertThat(cluster.alert().message()).contains("Possible cluster – needs investigation").contains("ratio cannot be calculated")
                .contains("not an outbreak confirmation");
        assertThat(cluster.alert().experimental()).isTrue();
    }

    @Test
    void twoCasesAreBelowTheHotelThreshold() {
        approve("SUR-05");
        gastroInRooms("CB-101", "CB-102");
        assertThat(rules(surveillance.evaluate(TODAY))).doesNotContain("SUR-05");
    }

    @Test
    void casesInOneRoomAreAHouseholdClusterNotAHotelCluster() {
        approve("SUR-05", "SUR-08");
        gastroInRooms("CB-201", "CB-201", "CB-201");
        SurveillanceService.Result r = surveillance.evaluate(TODAY);
        assertThat(rules(r)).contains("SUR-08").doesNotContain("SUR-05");
        assertThat(r.notes()).anyMatch(n -> n.contains("all in one household"));
    }

    /** The hotel sees that something may be going round in a hotel – never which room or patient. */
    @Test
    void theHotelSeesClustersOfItsHotelWithoutRoomsOrPatientsAndDoesNotUseUpTheDoctorsSignal() {
        approve("SUR-05", "SUR-08", "SUR-09");
        gastroInRooms("CB-101", "CB-102", "CB-103", "CB-103");
        SurveillanceService.Result hotel = surveillance.forHotel(TODAY, HOTEL);
        assertThat(rules(hotel)).containsExactly("SUR-05");
        assertThat(hotel.signals().get(0).lineList()).isEmpty();
        assertThat(hotel.rows()).isEmpty();
        assertThat(hotel.toString()).doesNotContain("CB-10");
        assertThat(surveillance.forHotel(TODAY, "Sunrise Resort").signals()).isEmpty(); // another hotel
        // the doctor looks afterwards: still a new signal, with the rooms
        SurveillanceService.Result doctor = surveillance.evaluate(TODAY);
        assertThat(rules(doctor)).contains("SUR-05", "SUR-08");
        assertThat(doctor.signals()).allMatch(s -> s.alert().repeatNote() == null);
    }

    @Test
    void aSteadyBaselineAtTheSameLevelIsNotASignal() {
        approve("SUR-05");
        // 8 cases in the 4 baseline weeks = 2 a week; 3 now is 1.5 x – below the experimental 2 x
        for (int d = 0; d < 8; d++) {
            visit(guest("CB-3" + d, TODAY.minusDays(40), TODAY.plusDays(5)), "Gastrointestinal", TODAY.minusDays(10 + 3L * d));
        }
        gastroInRooms("CB-101", "CB-102", "CB-103");
        assertThat(rules(surveillance.evaluate(TODAY))).doesNotContain("SUR-05");
    }

    @Test
    void theSameSignalIsNotRaisedAgainWithin14DaysUnlessCasesRise() {
        approve("SUR-05", "SUR-09");
        gastroInRooms("CB-101", "CB-102", "CB-103");
        assertThat(surveillance.evaluate(TODAY).signals().get(0).alert().repeatNote()).isNull();

        SurveillanceService.Signal again = surveillance.evaluate(TODAY).signals().stream()
                .filter(s -> s.alert().ruleCode().equals("SUR-05")).findFirst().orElseThrow();
        assertThat(again.alert().repeatNote()).startsWith("Already raised");
        assertThat(again.alert().severity()).isEqualTo("INFO");

        gastroInRooms("CB-104");
        SurveillanceService.Signal worse = surveillance.evaluate(TODAY).signals().stream()
                .filter(s -> s.alert().ruleCode().equals("SUR-05")).findFirst().orElseThrow();
        assertThat(worse.alert().repeatNote()).startsWith("Cases rose from 3 to 4");
    }

    @Test
    void withoutFourWeeksOfHistoryThereIsNoBaselineComparison() {
        jdbc.update("DELETE FROM encounters");
        approve("SUR-05", "SUR-07");
        gastroInRooms("CB-101", "CB-102", "CB-103");
        SurveillanceService.Result r = surveillance.evaluate(TODAY);
        assertThat(r.enoughHistory()).isFalse();
        assertThat(rules(r)).doesNotContain("SUR-05");
    }

    @Test
    void rulesThatAreNotApprovedRaiseNoSignal() {
        gastroInRooms("CB-101", "CB-102", "CB-103");
        SurveillanceService.Result r = surveillance.evaluate(TODAY);
        assertThat(r.signals()).isEmpty();
        assertThat(r.withheldRules()).contains("SUR-05");
    }

    @Test
    void oneEpisodePerPatientAndClassificationWithin14Days() {
        LocalDateTime d = TODAY.atStartOfDay();
        var visits = List.of(
                new SurveillanceService.Visit(1L, d.minusDays(20), "Respiratory", "GUEST", null),
                new SurveillanceService.Visit(1L, d.minusDays(10), "Respiratory", "GUEST", null), // same episode
                new SurveillanceService.Visit(1L, d.minusDays(5), "Respiratory", "GUEST", null),  // 15 days later: new
                new SurveillanceService.Visit(1L, d.minusDays(5), "Gastrointestinal", "GUEST", null));
        var episodes = SurveillanceService.episodes(visits, Map.of(), 14);
        assertThat(episodes).hasSize(3);
        assertThat(episodes.get(0).hotel()).isEqualTo("Outside hotels");
    }

    /** The hotel's occupancy does not reach the clinic (Dec 2026): the comparison says that it is not adjusted for it. */
    @Test
    void theComparisonSaysThatOccupancyIsNotKnown() {
        gastroInRooms("CB-101", "CB-102", "CB-103");
        assertThat(surveillance.evaluate(TODAY).rows()).isNotEmpty()
                .allMatch(row -> row.comparison().equals("count (not adjusted for occupancy)"));
    }
}
