package com.resortclinic.backend.statistics;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.List;
import java.util.Locale;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * GET /api/statistics/monthly?month=2026-11   (doctor only)
 * Everything is calculated from the saved data – nothing is typed in by hand.
 * Uses plain SQL so it only depends on the tables, not on the Java classes of the other modules.
 */
@RestController
public class StatisticsController {

    public record Group(String label, long count, BigDecimal percent) {
    }

    public record MonthlyReport(String month, String title, long totalCases, List<Group> byClassification,
                                List<Group> byNationality, List<Group> byPlaceOfStay, List<Group> byPatientType,
                                long followUpsCompleted, long followUpsMissed, long emergencies,
                                List<Group> topMedicines) {
    }

    private final JdbcTemplate jdbc;

    public StatisticsController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Percentage = cases in a group ÷ total cases × 100, rounded to one decimal. */
    public static BigDecimal percent(long part, long total) {
        if (total == 0) return BigDecimal.ZERO.setScale(1);
        return BigDecimal.valueOf(part * 100.0 / total).setScale(1, RoundingMode.HALF_UP);
    }

    @GetMapping("/api/statistics/monthly")
    @PreAuthorize("hasRole('DOCTOR')")
    public MonthlyReport monthly(@RequestParam(required = false) String month) {
        YearMonth ym = month == null ? YearMonth.now() : YearMonth.parse(month);
        Date from = Date.valueOf(ym.atDay(1));
        Date to = Date.valueOf(ym.plusMonths(1).atDay(1));

        long total = count("SELECT COUNT(*) FROM encounters WHERE visit_datetime >= ? AND visit_datetime < ?", from, to);

        List<Group> byClassification = groups("""
                SELECT c.name AS label, COUNT(*) AS n FROM encounters e
                JOIN classifications c ON c.id = e.classification_id
                WHERE e.visit_datetime >= ? AND e.visit_datetime < ?
                GROUP BY c.name ORDER BY n DESC, label""", total, from, to);
        List<Group> byNationality = groups("""
                SELECT p.nationality AS label, COUNT(*) AS n FROM encounters e
                JOIN patients p ON p.id = e.patient_id
                WHERE e.visit_datetime >= ? AND e.visit_datetime < ?
                GROUP BY p.nationality ORDER BY n DESC, label""", total, from, to);
        List<Group> byPlace = groups("""
                SELECT COALESCE(p.place_of_stay, 'Unknown') AS label, COUNT(*) AS n FROM encounters e
                JOIN patients p ON p.id = e.patient_id
                WHERE e.visit_datetime >= ? AND e.visit_datetime < ?
                GROUP BY COALESCE(p.place_of_stay, 'Unknown') ORDER BY n DESC, label""", total, from, to);
        List<Group> byType = groups("""
                SELECT p.patient_type AS label, COUNT(*) AS n FROM encounters e
                JOIN patients p ON p.id = e.patient_id
                WHERE e.visit_datetime >= ? AND e.visit_datetime < ?
                GROUP BY p.patient_type ORDER BY n DESC, label""", total, from, to);

        long completed = count("""
                SELECT COUNT(*) FROM follow_ups
                WHERE status = 'COMPLETED' AND appointment_date >= ? AND appointment_date < ?""", from, to);
        long missed = count("""
                SELECT COUNT(*) FROM follow_ups
                WHERE status = 'MISSED' AND appointment_date >= ? AND appointment_date < ?""", from, to);
        long emergencies = count("SELECT COUNT(*) FROM emergency_alerts WHERE created_at >= ? AND created_at < ?",
                from, to);

        long unitsPrescribed = count("""
                SELECT COALESCE(SUM(pr.quantity), 0) FROM prescriptions pr
                JOIN encounters e ON e.id = pr.encounter_id
                WHERE e.visit_datetime >= ? AND e.visit_datetime < ?""", from, to);
        List<Group> topMedicines = groups("""
                SELECT m.name AS label, SUM(pr.quantity) AS n FROM prescriptions pr
                JOIN encounters e ON e.id = pr.encounter_id
                JOIN medications m ON m.id = pr.medication_id
                WHERE e.visit_datetime >= ? AND e.visit_datetime < ?
                GROUP BY m.name ORDER BY n DESC, label LIMIT 5""", unitsPrescribed, from, to);

        String title = ym.getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH) + " " + ym.getYear()
                + " Clinic Report";
        return new MonthlyReport(ym.toString(), title, total, byClassification, byNationality, byPlace, byType,
                completed, missed, emergencies, topMedicines);
    }

    private long count(String sql, Object... args) {
        Long n = jdbc.queryForObject(sql, Long.class, args);
        return n == null ? 0 : n;
    }

    private List<Group> groups(String sql, long total, Object... args) {
        return jdbc.query(sql, (rs, i) -> new Group(rs.getString("label"), rs.getLong("n"),
                percent(rs.getLong("n"), total)), args);
    }
}
