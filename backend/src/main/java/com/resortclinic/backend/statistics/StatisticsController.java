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
}
