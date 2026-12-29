package com.resortclinic.backend.statistics;

import java.time.YearMonth;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.resortclinic.backend.statistics.StatisticsService.Report;
import com.resortclinic.backend.user.CurrentUserService;

/**
 * GET /api/statistics/monthly?month=2026-11   (doctor and hotel)
 * GET /api/statistics/rooms?month=2026-11     (doctor and hotel) the same month per hotel room (RoomStatistics)
 * The clinic's monthly report: the ONLY clinic data the hotel may see (decision of Dec 28, 2026). Counts only, never a name or
 * a diagnosis of a person. A hotel's reception gets only the rooms of its own hotel; the central account gets all of them.
 */
@RestController
public class StatisticsController {

    private final StatisticsService statistics;
    private final RoomStatistics rooms;
    private final CurrentUserService currentUser;

    public StatisticsController(StatisticsService statistics, RoomStatistics rooms, CurrentUserService currentUser) {
        this.statistics = statistics;
        this.rooms = rooms;
        this.currentUser = currentUser;
    }

    @GetMapping("/api/statistics/monthly")
    @PreAuthorize("hasAnyRole('DOCTOR','HOTEL')")
    public Report monthly(@RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth month) {
        return statistics.report(month == null ? YearMonth.now() : month);
    }

    /** GET /api/statistics/rooms?month=2026-12 – only rooms whose guests used the clinic; no hotel guest counts. */
    @GetMapping("/api/statistics/rooms")
    @PreAuthorize("hasAnyRole('DOCTOR','HOTEL')")
    public List<RoomStatistics.Room> rooms(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth month) {
        var user = currentUser.require(jwt);
        String hotelCode = user.getHotelCode(); // null: the doctor and the central hotel account
        boolean doctor = user.getRole() == com.resortclinic.backend.user.Role.DOCTOR;
        return rooms.rooms(month == null ? YearMonth.now() : month).stream()
                .filter(r -> hotelCode == null || r.room().startsWith(hotelCode + "-"))
                .map(r -> doctor ? r : r.forHotel()).toList();
    }
}
