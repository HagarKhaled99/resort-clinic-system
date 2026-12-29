package com.resortclinic.backend.demo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;
import com.resortclinic.backend.support.TestTokens;

/**
 * The synthetic demo data (db/demo/V900) loads on H2 and is consistent: every checked-in guest can log in
 * with 1234, the follow-up planned at Anna's visit is in her room login, no stock is negative.
 * Own in-memory database, so the other tests keep the small data of db/migration.
 */
@SpringBootTest(properties = {
        "spring.flyway.locations=classpath:db/migration,classpath:db/demo",
        "spring.datasource.url=jdbc:h2:mem:demodata;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH"})
@AutoConfigureMockMvc
@Import(TestTokens.class)
@Transactional
class DemoDataTests {

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private TestTokens tokens;

    private long count(String sql) {
        return jdbc.queryForObject(sql, Long.class);
    }

    private String roomToken(String room) throws Exception {
        String body = mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"password\":\"1234\",\"role\":\"patient\"}".formatted(room)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(body, "$.token");
    }

    /** The person (by patient id, or the main guest) sets their PIN with the demo code of the clinic desk (V951). */
    private String identity(String token, String room, Long patientId) throws Exception {
        Map<String, Object> person = jdbc.queryForMap("""
                SELECT s.guest_ref, p.date_of_birth FROM hotel.guest_stays s JOIN users u ON u.id = s.room_account_id
                JOIN patient_stays l ON l.guest_ref = s.guest_ref JOIN patients p ON p.id = l.patient_id
                WHERE u.username = ? AND s.checked_out_at IS NULL AND (p.id = ? OR (? IS NULL AND s.main_guest))""",
                room.toLowerCase(), patientId, patientId);
        String body = mockMvc.perform(post("/api/room/guests/" + person.get("guest_ref") + "/identity/setup").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"DEMO2468\",\"dateOfBirth\":\"%s\",\"pin\":\"2468\"}".formatted(person.get("date_of_birth"))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.token");
    }

    @Test
    void everyPartOfTheSystemHasData() {
        assertThat(count("SELECT COUNT(*) FROM patients")).isGreaterThanOrEqualTo(20);
        assertThat(count("SELECT COUNT(*) FROM encounters")).isGreaterThanOrEqualTo(20);
        assertThat(count("SELECT COUNT(DISTINCT classification_id) FROM encounters")).isEqualTo(7);
        assertThat(count("SELECT COUNT(DISTINCT status) FROM follow_ups")).isEqualTo(4); // done, missed, planned, requested
        assertThat(count("SELECT COUNT(*) FROM emergency_alerts WHERE status = 'PENDING_REVIEW'")).isZero(); // no nurse triage (V19, V903)
        assertThat(count("SELECT COUNT(*) FROM intake_forms")).isGreaterThanOrEqualTo(5);
        assertThat(count("SELECT COUNT(*) FROM password_reset_requests WHERE status = 'PENDING'")).isEqualTo(1);
        // hotel.guest_stays (V13 + V901 + V904, moved by V950): one open stay per person in a room, closed stays for the guests who left,
        // and Anna's stay from last year (a returning guest = the same patient with two stays)
        assertThat(count("SELECT COUNT(*) FROM hotel.guest_stays WHERE checked_out_at IS NULL AND main_guest")).isEqualTo(count("""
                SELECT COUNT(*) FROM users WHERE role = 'PATIENT' AND phone_number IS NULL AND active"""));
        assertThat(count("SELECT COUNT(*) FROM users WHERE role = 'PATIENT' AND phone_number IS NULL AND patient_id IS NOT NULL")).isZero();
        assertThat(count("SELECT COUNT(*) FROM hotel.guest_stays WHERE full_name IS NULL")).isZero();
        // families (V904): companions who never used the clinic have no patient record, children have their parent
        assertThat(count("SELECT COUNT(*) FROM hotel.guest_stays h WHERE checked_out_at IS NULL AND NOT EXISTS (SELECT 1 FROM patient_stays l WHERE l.guest_ref = h.guest_ref)")).isGreaterThanOrEqualTo(4);
        assertThat(count("SELECT COUNT(*) FROM hotel.guest_stays WHERE guardian_stay_id IS NOT NULL")).isGreaterThanOrEqualTo(5);
        // only people who USED the clinic are patients: Lena (swimmer's ear) is one, her father Markus is not
        assertThat(count("SELECT COUNT(*) FROM patients WHERE full_name IN ('Markus Müller', 'Elena Petrova', 'Omar Haddad')")).isZero();
        assertThat(count("SELECT COUNT(*) FROM patients WHERE full_name = 'Lena Müller'")).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM hotel.guest_stays WHERE checked_out_at IS NOT NULL")).isGreaterThanOrEqualTo(4);
        assertThat(count("SELECT COUNT(*) FROM patient_stays s JOIN patients p ON p.id = s.patient_id "
                + "WHERE p.full_name = 'Anna Müller'")).isEqualTo(2);
        // the example query of docs/DATABASE.md: patients who left the hotel, with their visits during the stay
        List<Map<String, Object>> left = jdbc.queryForList("""
                SELECT p.full_name, s.room, s.arrival_date, s.ended_at, COUNT(e.id) AS visits
                FROM patient_stays s
                JOIN patients p        ON p.id = s.patient_id
                LEFT JOIN encounters e ON e.patient_id = s.patient_id
                                      AND e.visit_datetime BETWEEN s.arrival_date AND s.ended_at
                WHERE s.ended_at IS NOT NULL
                GROUP BY p.full_name, s.room, s.arrival_date, s.ended_at
                ORDER BY s.ended_at DESC""");
        assertThat(left).extracting(r -> r.get("full_name")).contains("Dmitri Volkov", "Claire Dubois", "Thomas Wright");
        assertThat(left.stream().mapToLong(r -> ((Number) r.get("visits")).longValue()).sum()).isGreaterThanOrEqualTo(3);
        assertThat(count("SELECT COUNT(*) FROM medication_batches WHERE quantity < 0")).isZero();
        assertThat(count("SELECT COUNT(*) FROM medication_batches WHERE expiry_date < CURRENT_DATE")).isZero();
        assertThat(count("SELECT COUNT(*) FROM medication_batches WHERE expiry_date < CURRENT_DATE + 90")).isEqualTo(1);
        // stock = deliveries + prescriptions, for every batch
        assertThat(count("""
                SELECT COUNT(*) FROM medication_batches b
                WHERE b.quantity <> (SELECT COALESCE(SUM(m.quantity), 0) FROM stock_movements m WHERE m.batch_id = b.id)""")).isZero();
        // every prescription took its units from a batch
        assertThat(count("SELECT COUNT(*) FROM prescriptions p WHERE NOT EXISTS "
                + "(SELECT 1 FROM stock_movements m WHERE m.prescription_id = p.id)")).isZero();
    }

    @Test
    void checkedInGuestsMatchTheirRoomAndLogInWith1234() throws Exception {
        List<Map<String, Object>> rooms = jdbc.queryForList("""
                SELECT u.username, u.check_out_date, s.planned_departure, s.room FROM users u
                JOIN hotel.guest_stays s ON s.room_account_id = u.id AND s.checked_out_at IS NULL AND s.main_guest
                WHERE u.role = 'PATIENT' AND u.phone_number IS NULL AND u.active""");
        assertThat(rooms).hasSize(13);
        for (Map<String, Object> r : rooms) {
            assertThat(r.get("check_out_date")).as("departure of %s", r.get("username")).isEqualTo(r.get("planned_departure"));
            assertThat(r.get("username").toString()).isEqualTo(r.get("room").toString().toLowerCase());
            roomToken(r.get("username").toString());
        }
    }

    @Test
    void theFollowUpPlannedAtAnnasVisitIsInHerRoomLogin() throws Exception {
        String anna = roomToken("SR-214");
        mockMvc.perform(get("/api/appointments/mine").header("Authorization", anna).header("X-Identity-Token", identity(anna, "SR-214", null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].reason").value("Check the ear")) // Lena's follow-up, planned at her visit
                .andExpect(jsonPath("$[0].date").value(LocalDate.now().plusDays(1).toString()))
                .andExpect(jsonPath("$[0].source").value("ENCOUNTER"))
                .andExpect(jsonPath("$[?(@.status == 'REQUESTED')]").isNotEmpty()); // Anna's own booking
        // a missed check is still shown to the guest
        String dr101 = roomToken("DR-101");
        Long missedPatient = jdbc.queryForObject("""
                SELECT f.patient_id FROM follow_ups f JOIN patient_stays l ON l.patient_id = f.patient_id
                JOIN hotel.guest_stays s ON s.guest_ref = l.guest_ref AND s.checked_out_at IS NULL JOIN users u ON u.id = s.room_account_id WHERE u.username = 'dr-101' AND f.status = 'MISSED' ORDER BY f.id LIMIT 1""", Long.class);
        mockMvc.perform(get("/api/appointments/mine").header("Authorization", dr101)
                        .header("X-Identity-Token", identity(dr101, "DR-101", missedPatient)))
                .andExpect(jsonPath("$[?(@.status == 'MISSED')]").isNotEmpty());
    }

    @Test
    void theStaffPagesLoad() throws Exception {
        for (String url : List.of("/api/patients", "/api/encounters", "/api/medications", "/api/follow-ups",
                "/api/emergencies", "/api/medications/alerts", "/api/medications/movements",
                "/api/statistics/monthly", "/api/auth/password-reset-requests")) {
            mockMvc.perform(get(url).header("Authorization", tokens.doctor())).andExpect(status().isOk());
        }
        mockMvc.perform(get("/api/hotel/rooms").header("Authorization", tokens.hotel())).andExpect(status().isOk());
    }

    /** Inside 09:00–11:00 or 18:00–20:00 (clinic_settings), on a 30-minute slot when booked. */
    private static boolean inClinicHours(java.time.LocalTime t) {
        int m = t.getHour() * 60 + t.getMinute();
        return (m >= 9 * 60 && m < 11 * 60) || (m >= 18 * 60 && m < 20 * 60);
    }

    @Test
    void theDemoFollowsTheDoctorsDayOneDoctorThreeNursesAndBookingsOnlyInClinicHours() {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE role = 'DOCTOR'", Long.class)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE role = 'NURSE'", Long.class)).isEqualTo(3L);

        List<Map<String, Object>> bookings = jdbc.queryForList("SELECT appointment_date, appointment_time, status FROM follow_ups");
        assertThat(bookings).isNotEmpty().allSatisfy(b -> {
            java.time.LocalTime t = ((java.sql.Time) b.get("appointment_time")).toLocalTime();
            assertThat(inClinicHours(t)).as("booking at %s", t).isTrue();
            assertThat(t.getMinute() % 30).as("slot at %s", t).isZero();
        });
        // one doctor: never two active bookings in the same slot
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM (SELECT appointment_date, appointment_time FROM follow_ups WHERE status <> 'DECLINED'
                GROUP BY appointment_date, appointment_time HAVING COUNT(*) > 1) x""", Long.class)).isZero();

        // one doctor: a walk-in visit (not from a booking) never falls into the slot of an active booking that day
        List<Map<String, Object>> clashes = jdbc.queryForList("""
                SELECT e.complaint, e.visit_datetime, f.appointment_time FROM encounters e
                JOIN follow_ups f ON f.appointment_date = CAST(e.visit_datetime AS DATE) AND f.booked_slot IS NOT NULL
                WHERE e.follow_up_id IS NULL
                  AND CAST(e.visit_datetime AS TIME) >= f.appointment_time
                  AND CAST(e.visit_datetime AS TIME) < f.appointment_time + INTERVAL '30' MINUTE""");
        assertThat(clashes).as("walk-ins in a booked slot").isEmpty();

        // walk-in visits inside the hours; outside only after an emergency report
        List<String> outside = jdbc.queryForList("""
                SELECT complaint FROM encounters WHERE NOT (
                  (EXTRACT(HOUR FROM visit_datetime) BETWEEN 9 AND 10) OR (EXTRACT(HOUR FROM visit_datetime) BETWEEN 18 AND 19))
                ORDER BY complaint""", String.class);
        assertThat(outside).hasSize(3).allSatisfy(c -> assertThat(c).containsAnyOf("chest", "bathroom", "nuts"));
        // ...and each of them has the emergency report of that patient that day
        assertThat(count("""
                SELECT COUNT(*) FROM encounters e WHERE NOT (
                  (EXTRACT(HOUR FROM e.visit_datetime) BETWEEN 9 AND 10) OR (EXTRACT(HOUR FROM e.visit_datetime) BETWEEN 18 AND 19))
                AND NOT EXISTS (SELECT 1 FROM emergency_alerts a WHERE a.reporter_patient_id = e.patient_id
                                AND CAST(a.created_at AS DATE) = CAST(e.visit_datetime AS DATE))""")).isZero();
    }

    /** The doctor's feedback (Dec 2026): the old demo had four emergencies on one day – a resort clinic does not. */
    @Test
    void theDemoLooksLikeARealResortClinic() {
        assertThat(count("SELECT COUNT(*) FROM emergency_alerts WHERE status IN ('PENDING_REVIEW', 'SENT', 'ACKNOWLEDGED', 'ON_THE_WAY')"))
                .as("open emergencies").isZero();
        assertThat(count("SELECT COUNT(*) FROM emergency_alerts")).isBetween(2L, 6L);
        assertThat(count("""
                SELECT COUNT(*) FROM (SELECT CAST(created_at AS DATE) d FROM emergency_alerts WHERE status <> 'DECLINED'
                GROUP BY CAST(created_at AS DATE) HAVING COUNT(*) > 1) x""")).as("days with two emergencies").isZero();
        assertThat(count("""
                SELECT COUNT(*) FROM (SELECT CAST(visit_datetime AS DATE) d FROM encounters
                GROUP BY CAST(visit_datetime AS DATE) HAVING COUNT(*) > 4) x""")).as("days with more than 4 of the 8 slots").isZero();
        // a declined report carries the doctor's answer (columns renamed in V905.1)
        assertThat(count("SELECT COUNT(*) FROM emergency_alerts WHERE status = 'DECLINED' AND doctor_advice IS NOT NULL "
                + "AND declined_by = (SELECT id FROM users WHERE username = 'doctor')")).isEqualTo(1);
    }

    @Test
    void everyDemoPersonHasAPassportNumberAndAStayKeepsThePatientsNumber() {
        assertThat(count("SELECT COUNT(*) FROM patients WHERE passport_number IS NULL")).isZero();
        assertThat(count("SELECT COUNT(*) FROM hotel.guest_stays WHERE passport_number IS NULL")).isZero();
        assertThat(count("""
                SELECT COUNT(*) FROM hotel.guest_stays s JOIN patient_stays l ON l.guest_ref = s.guest_ref JOIN patients p ON p.id = l.patient_id
                WHERE s.passport_number <> p.passport_number""")).isZero();
        // nobody is checked in twice with the same passport
        assertThat(count("""
                SELECT COUNT(*) FROM (SELECT passport_number FROM hotel.guest_stays WHERE checked_out_at IS NULL
                                      GROUP BY passport_number HAVING COUNT(*) > 1) d""")).isZero();
    }

    @Test
    void aRecordedAllergyIsNeverReadAsUnknown() {
        // V911: otherwise the medicine check would skip "Penicillin (rash)" as "allergy status unknown"
        assertThat(count("SELECT COUNT(*) FROM patients WHERE allergy_status = 'UNKNOWN' AND TRIM(allergies) <> ''")).isZero();
        assertThat(count("SELECT COUNT(*) FROM patients WHERE full_name = 'Anna Müller' AND allergy_status = 'DOCUMENTED'"))
                .isEqualTo(1);
    }

    /** V953: about three months of ordinary clinic work before the three weeks of V906. */
    @Test
    void theClinicHasAHistoryOfOrdinaryVisitsWithoutEmergencies() {
        String history = " FROM encounters e WHERE e.submission_id LIKE 'history-%'";
        assertThat(count("SELECT COUNT(*)" + history)).isGreaterThan(120);
        assertThat(count("SELECT COUNT(DISTINCT EXTRACT(MONTH FROM e.visit_datetime))" + history)).isGreaterThanOrEqualTo(3);
        assertThat(count("SELECT COUNT(*)" + history + " AND e.visit_datetime >= CURRENT_DATE")).as("visits in the future").isZero();
        assertThat(count("SELECT COUNT(DISTINCT e.complaint)" + history)).as("different complaints").isGreaterThan(90);
        assertThat(count("SELECT COUNT(*) FROM (SELECT full_name FROM patients GROUP BY full_name HAVING COUNT(*) > 1) x")).as("same name twice").isZero();
        // every visit is complete: vital signs, complaint and diagnosis as items, allergy question answered
        assertThat(count("SELECT COUNT(*)" + history + " AND NOT EXISTS (SELECT 1 FROM vital_signs v WHERE v.encounter_id = e.id)")).isZero();
        assertThat(count("SELECT COUNT(*)" + history + " AND (SELECT COUNT(*) FROM encounter_items i WHERE i.encounter_id = e.id "
                + "AND i.kind IN ('MAIN_COMPLAINT', 'DIAGNOSIS')) <> 2")).isZero();
        assertThat(count("SELECT COUNT(*) FROM patients p WHERE p.allergy_status = 'UNKNOWN' AND EXISTS (SELECT 1" + history + " AND e.patient_id = p.id)")).isZero();
        // no emergency belongs to it, and nothing stays open in the past
        assertThat(count("SELECT COUNT(*) FROM emergency_alerts a WHERE EXISTS (SELECT 1" + history + " AND e.patient_id = a.reporter_patient_id)")).isZero();
        assertThat(count("SELECT COUNT(*) FROM follow_ups f WHERE f.status IN ('UPCOMING', 'REQUESTED') AND f.appointment_date < CURRENT_DATE "
                + "AND EXISTS (SELECT 1" + history + " AND e.patient_id = f.patient_id)")).isZero();
        // a finished appointment has its visit, at the booked time
        assertThat(count("""
                SELECT COUNT(*) FROM follow_ups f JOIN encounters e ON e.follow_up_id = f.id WHERE e.submission_id LIKE 'history-%'
                AND (f.status <> 'COMPLETED' OR f.patient_id <> e.patient_id OR CAST(e.visit_datetime AS DATE) <> f.appointment_date)""")).isZero();
    }
}
