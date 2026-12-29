package com.resortclinic.backend.demo;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * The invented history of the published demonstration site (db/live-history/V954): it loads without db/demo,
 * only adds rows, and its stock, stays and visits fit together.
 */
@SpringBootTest(properties = {
        "spring.flyway.locations=classpath:db/migration,classpath:db/live-history",
        "spring.datasource.url=jdbc:h2:mem:livehistory;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH"})
@Transactional
class LiveHistoryTests {

    @Autowired private JdbcTemplate jdbc;

    private long count(String sql) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + sql, Long.class);
    }

    @Test
    void threeMonthsOfVisitsWithoutEmergencies() {
        assertThat(count("encounters WHERE submission_id LIKE 'history-%'")).isGreaterThan(150);
        assertThat(count("encounters WHERE submission_id LIKE 'history-%' AND visit_datetime >= CURRENT_DATE")).isZero();
        assertThat(count("encounters WHERE submission_id LIKE 'history-%' AND visit_datetime < CURRENT_DATE - 80")).isPositive();
        assertThat(count("encounters e WHERE NOT EXISTS (SELECT 1 FROM vital_signs v WHERE v.encounter_id = e.id) AND submission_id LIKE 'history-%'")).isZero();
        assertThat(count("follow_ups WHERE status = 'UPCOMING' AND appointment_date > CURRENT_DATE")).isPositive();
        assertThat(count("emergency_alerts")).isZero();
    }

    @Test
    void theStockOfTheNewBatchesIsTheSumOfTheirMovements() {
        assertThat(count("""
                medication_batches b WHERE EXISTS (SELECT 1 FROM stock_movements s WHERE s.batch_id = b.id AND s.note = 'Delivery from the pharmacy wholesaler')
                AND (b.quantity < 0 OR b.quantity <> (SELECT SUM(s.quantity) FROM stock_movements s WHERE s.batch_id = b.id))""")).isZero();
        assertThat(count("prescriptions r JOIN encounters e ON e.id = r.encounter_id WHERE e.submission_id LIKE 'history-%'"))
                .isEqualTo(count("stock_movements WHERE type = 'DISPENSED' AND prescription_id IS NOT NULL")).isGreaterThan(150);
        assertThat(count("(SELECT name FROM medications GROUP BY name HAVING COUNT(*) > 1) d")).isZero();
        assertThat(count("medications m WHERE m.name = 'Ciprofloxacin 500mg' AND EXISTS (SELECT 1 FROM medication_ingredients i WHERE i.medication_id = m.id)")).isEqualTo(1);
    }

    @Test
    void guestsWhoAreStillInTheHotelHaveARoomLoginWithoutAPassword() {
        assertThat(count("hotel.guest_stays WHERE checked_out_at IS NULL AND planned_departure < CURRENT_DATE")).isZero();
        assertThat(count("hotel.guest_stays WHERE checked_out_at IS NOT NULL AND checked_out_at >= CURRENT_DATE")).isZero();
        // SR-214 is the room of db/migration
        long open = count("hotel.guest_stays WHERE checked_out_at IS NULL AND main_guest AND room <> 'SR-214'");
        assertThat(open).isGreaterThan(5);
        assertThat(count("hotel.guest_stays s JOIN users u ON u.id = s.room_account_id WHERE s.checked_out_at IS NULL AND s.main_guest AND u.password_hash = '!'")).isEqualTo(open);
    }

    /** What the site already has is never touched: the only UPDATEs are on rows of the same file. */
    @Test
    void itDeletesNothing() throws Exception {
        String sql = new ClassPathResource("db/live-history/V954__clinic_history_live.sql").getContentAsString(StandardCharsets.UTF_8);
        assertThat(sql).doesNotContain("DELETE FROM");
        assertThat(sql.lines().filter(l -> l.startsWith("UPDATE medications"))).allMatch(l -> l.contains("demo_history_new_medicine"));
        assertThat(sql.lines().filter(l -> l.startsWith("UPDATE encounters"))).allMatch(l -> l.contains("submission_id = 'history-"));
        assertThat(sql.lines().filter(l -> l.startsWith("UPDATE hotel.guest_stays"))).allMatch(l -> l.contains("guest_ref = '") || l.contains("SELECT u.id"));
    }
}
