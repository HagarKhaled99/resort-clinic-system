package com.resortclinic.backend.hotel;

import java.sql.Date;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * The hotel's own month: guests, arrivals, departures and nights per room – calculated from hotel.guest_stays only
 * The clinic's monthly statistics, which the hotel may see too, come from the clinic itself (statistics.StatisticsController).
 */
@Service
public class HotelStatistics {

    public record Group(String label, long count) {
    }

    public record Day(LocalDate date, long count) {
    }

    /** nights = nights somebody slept in the room this month (a family of four counts once). */
    public record Room(String room, String hotel, long guests, long nights) {
    }

    public record Report(String month, String hotel, long guests, long arrivals, long departures, long roomsUsed,
                         long roomNights, List<Group> byNationality, List<Day> guestsPerDay, List<Room> rooms) {
    }

    private record Stay(String room, String hotel, String nationality, LocalDate from, LocalDate to) {
    }

    private final JdbcTemplate jdbc;

    public HotelStatistics(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** hotel = only that hotel's rooms (a reception); null = the whole resort (central system). */
    public Report report(YearMonth ym, String hotel) {
        LocalDate first = ym.atDay(1);
        LocalDate next = ym.plusMonths(1).atDay(1);
        String until = "COALESCE(CAST(checked_out_at AS DATE), planned_departure)";
        List<Object> args = new ArrayList<>(List.of(Date.valueOf(next), Date.valueOf(first)));
        String sql = "SELECT room, hotel, nationality, arrival_date, " + until + " AS until_date FROM hotel.guest_stays"
                + " WHERE arrival_date < ? AND " + until + " >= ?";
        if (hotel != null) {
            sql += " AND hotel = ?";
            args.add(hotel);
        }
        List<Stay> stays = jdbc.query(sql + " ORDER BY room, arrival_date", (rs, i) -> new Stay(rs.getString("room"),
                rs.getString("hotel"), rs.getString("nationality"), rs.getDate("arrival_date").toLocalDate(),
                rs.getDate("until_date").toLocalDate()), args.toArray());

        Map<String, Long> nationalities = new TreeMap<>();
        Map<LocalDate, Long> perDay = new TreeMap<>();
        Map<String, Set<LocalDate>> nights = new LinkedHashMap<>();
        Map<String, Long> guests = new LinkedHashMap<>();
        Map<String, String> hotels = new LinkedHashMap<>();
        for (Stay s : stays) {
            nationalities.merge(s.nationality(), 1L, Long::sum);
            guests.merge(s.room(), 1L, Long::sum);
            hotels.put(s.room(), s.hotel());
            Set<LocalDate> roomNights = nights.computeIfAbsent(s.room(), r -> new HashSet<>());
            LocalDate from = s.from().isBefore(first) ? first : s.from();
            LocalDate to = s.to().isAfter(next) ? next : s.to();
            for (long i = 0; i < ChronoUnit.DAYS.between(from, to); i++) {
                perDay.merge(from.plusDays(i), 1L, Long::sum);
                roomNights.add(from.plusDays(i));
            }
        }
        List<Room> rooms = guests.keySet().stream()
                .map(r -> new Room(r, hotels.get(r), guests.get(r), nights.get(r).size())).toList();
        return new Report(ym.toString(), hotel, stays.size(),
                stays.stream().filter(s -> !s.from().isBefore(first)).count(),
                stays.stream().filter(s -> s.to().isBefore(next)).count(),
                rooms.size(), rooms.stream().mapToLong(Room::nights).sum(),
                nationalities.entrySet().stream().map(e -> new Group(e.getKey(), e.getValue()))
                        .sorted(Comparator.comparingLong(Group::count).reversed().thenComparing(Group::label)).toList(),
                perDay.entrySet().stream().map(e -> new Day(e.getKey(), e.getValue())).toList(), rooms);
    }
}
