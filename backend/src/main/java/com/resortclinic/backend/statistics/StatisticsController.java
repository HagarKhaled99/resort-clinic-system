package com.resortclinic.backend.statistics;

import java.time.YearMonth;
import java.util.List;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.resortclinic.backend.statistics.StatisticsService.Report;

/**
 * GET /api/statistics/monthly?month=2026-11   (doctor only)
 * GET /api/statistics/rooms?month=2026-11     (doctor only) the same month per hotel room (RoomStatistics)
 * The clinic's monthly report – the same calculation as the hotels' dashboard (StatisticsService).
 */
@RestController
public class StatisticsController {

    private final StatisticsService statistics;
    private final RoomStatistics rooms;

    public StatisticsController(StatisticsService statistics, RoomStatistics rooms) {
        this.statistics = statistics;
        this.rooms = rooms;
    }

    @GetMapping("/api/statistics/monthly")
    @PreAuthorize("hasRole('DOCTOR')")
    public Report monthly(@RequestParam(required = false) String month) {
        return statistics.report(month == null ? YearMonth.now() : YearMonth.parse(month), null);
    }

    /** GET /api/statistics/rooms?month=2026-12 – only rooms whose guests used the clinic; no hotel guest counts. */
    @GetMapping("/api/statistics/rooms")
    @PreAuthorize("hasRole('DOCTOR')")
    public List<RoomStatistics.Room> rooms(@RequestParam(required = false) String month) {
        return rooms.rooms(month == null ? YearMonth.now() : YearMonth.parse(month), null).stream()
                .filter(RoomStatistics.Room::usedClinic).map(RoomStatistics.Room::forClinic).toList();
    }
}
