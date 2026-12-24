package com.resortclinic.backend.emergency;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** An unanswered emergency rings again every minute for 10 minutes; an answered one never does. */
@SpringBootTest
@Transactional
class EmergencyReminderJobTests {

    @Autowired private EmergencyReminderJob job;
    @Autowired private EmergencyAlertRepository alerts;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private jakarta.persistence.EntityManager em;

    private EmergencyAlert reportedMinutesAgo(int minutes) {
        EmergencyAlert a = alerts.saveAndFlush(new EmergencyAlert("Chest pain", "Pool bar", null, null, null, null,
                EmergencyAlert.ReporterRole.GUEST, null, "Guest"));
        jdbc.update("UPDATE emergency_alerts SET created_at = ? WHERE id = ?", LocalDateTime.now().minusMinutes(minutes), a.getId());
        return a;
    }

    @Test
    void onlyUnansweredEmergenciesBetweenOneAndTenMinutesRingAgain() {
        Long waiting = reportedMinutesAgo(3).getId();
        Long fresh = reportedMinutesAgo(0).getId();      // the first ring was just now
        Long old = reportedMinutesAgo(30).getId();       // gave up after 10 minutes
        Long answered = reportedMinutesAgo(3).getId();
        jdbc.update("UPDATE emergency_alerts SET status = 'ACKNOWLEDGED' WHERE id = ?", answered);
        em.clear(); // the job reads the rows as they are in the database

        var ids = job.unanswered(LocalDateTime.now()).stream().map(EmergencyAlert::getId).toList();
        assertThat(ids).contains(waiting).doesNotContain(fresh, old, answered);
    }
}
