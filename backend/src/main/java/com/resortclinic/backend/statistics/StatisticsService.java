package com.resortclinic.backend.statistics;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.List;
import java.util.Locale;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * The ONE calculation of the clinic's monthly figures. The doctor's Statistics page (GET /api/statistics/monthly)
 * and the hotels' dashboard (GET /api/hotel/statistics) both use it, so they always show the same numbers.
 * Everything comes from the saved data (plain SQL on the tables) – nothing is typed in by hand.
 * Only counts and percentages: no names, rooms or a single guest's diagnosis.
 */
@Service
public class StatisticsService {

    public record Group(String label, long count, BigDecimal percent) {
    }

    public record Day(LocalDate date, long count) {
    }

    /** ownHotel* are only filled for a hotel reception (its own guests' share); null/empty otherwise. */
    public record Report(String month, String title, long totalCases, long patientsSeen,
                         List<Group> byClassification, List<Group> byNationality, List<Group> byPlaceOfStay,
                         List<Group> byPatientType, List<Day> casesPerDay,
                         long followUpsCompleted, long followUpsMissed, long emergencies, List<Group> topMedicines,
                         String ownHotel, Long ownHotelCases, List<Group> ownHotelByClassification) {
    }

    private static final String IN_MONTH = "e.visit_datetime >= ? AND e.visit_datetime < ?";

    private final JdbcTemplate jdbc;

    public StatisticsService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Percentage = cases in a group ÷ total cases × 100, rounded to one decimal. */
    public static BigDecimal percent(long part, long total) {
        if (total == 0) return BigDecimal.ZERO.setScale(1);
        return BigDecimal.valueOf(part * 100.0 / total).setScale(1, RoundingMode.HALF_UP);
    }
}
