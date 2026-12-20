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
}
