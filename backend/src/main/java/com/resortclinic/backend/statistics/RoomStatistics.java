package com.resortclinic.backend.statistics;

import java.sql.Date;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * The clinic's statistics per hotel room for a month (owner: Hagar; feedback Dec 2026: "individual statistics for each
 * room"). Only the clinic's own data: patients who registered with a room (patient_stays), and every visit, emergency
 * report and appointment on the days they stayed there – a guest who moved rooms is counted in the right room each time.
 * Counts only, never a diagnosis or a name. For the doctor and the hotel (StatisticsController).
 */
@Service
public class RoomStatistics {

    /** appointments and missed: only for the doctor (Dec 29, 2026) – left out of the hotel's answer, not sent as 0. */
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    public record Room(String room, String hotel, long clinicPatients, long visits, long emergencies,
                       Long appointments, Long missed) {

        Room forHotel() {
            return new Room(room, hotel, clinicPatients, visits, emergencies, null, null);
        }
    }

    private record Stay(String room, String hotel, Long patientId, LocalDate from, LocalDate to) {
    }

    private static final class Counts {
        final String room;
        final String hotel;
        final Set<Long> patients = new HashSet<>();
        long visits;
        long emergencies;
        long appointments;
        long missed;

        Counts(String room, String hotel) {
            this.room = room;
            this.hotel = hotel;
        }
    }

    private final JdbcTemplate jdbc;

    public RoomStatistics(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Every room with a registered patient during the month. */
    public List<Room> rooms(YearMonth ym) {
        Date from = Date.valueOf(ym.atDay(1));
        Date to = Date.valueOf(ym.plusMonths(1).atDay(1));
        String until = "COALESCE(CAST(ended_at AS DATE), planned_departure, CURRENT_DATE)";
        List<Stay> stays = jdbc.query("SELECT room, hotel, patient_id, arrival_date, " + until + " AS until_date"
                + " FROM patient_stays WHERE room IS NOT NULL AND arrival_date < ? AND " + until + " >= ?"
                + " AND guest_ref NOT LIKE 'EMP-%' ORDER BY room, arrival_date", (rs, i) -> new Stay(
                rs.getString("room"), rs.getString("hotel"), rs.getLong("patient_id"),
                rs.getDate("arrival_date").toLocalDate(), rs.getDate("until_date").toLocalDate()), to, from);

        Map<String, Counts> byRoom = new LinkedHashMap<>();
        Map<Long, List<Stay>> byPatient = new LinkedHashMap<>();
        for (Stay s : stays) {
            Counts c = byRoom.computeIfAbsent(s.room(), r -> new Counts(r, s.hotel()));
            c.patients.add(s.patientId());
            byPatient.computeIfAbsent(s.patientId(), p -> new ArrayList<>()).add(s);
        }
        if (byPatient.isEmpty()) return result(byRoom);

        jdbc.query("SELECT patient_id, CAST(visit_datetime AS DATE) AS d FROM encounters"
                        + " WHERE visit_datetime >= ? AND visit_datetime < ?",
                rs -> { Counts c = roomOf(byPatient, byRoom, rs.getLong("patient_id"), rs.getDate("d")); if (c != null) c.visits++; },
                from, to);
        jdbc.query("SELECT reporter_patient_id, CAST(created_at AS DATE) AS d FROM emergency_alerts"
                        + " WHERE reporter_patient_id IS NOT NULL AND created_at >= ? AND created_at < ?",
                rs -> { Counts c = roomOf(byPatient, byRoom, rs.getLong("reporter_patient_id"), rs.getDate("d")); if (c != null) c.emergencies++; },
                from, to);
        jdbc.query("SELECT patient_id, appointment_date AS d, status FROM follow_ups"
                        + " WHERE status NOT IN ('DECLINED', 'CANCELLED') AND appointment_date >= ? AND appointment_date < ?",
                rs -> {
                    Counts c = roomOf(byPatient, byRoom, rs.getLong("patient_id"), rs.getDate("d"));
                    if (c == null) return;
                    c.appointments++;
                    if ("MISSED".equals(rs.getString("status"))) c.missed++;
                }, from, to);
        return result(byRoom);
    }

    /** The room the patient stayed in on that day (null: not a hotel guest then, e.g. a resort employee). */
    private static Counts roomOf(Map<Long, List<Stay>> byPatient, Map<String, Counts> byRoom, long patientId, Date day) {
        LocalDate d = day.toLocalDate();
        for (Stay s : byPatient.getOrDefault(patientId, List.of())) {
            if (!d.isBefore(s.from()) && !d.isAfter(s.to())) return byRoom.get(s.room());
        }
        return null;
    }

    private static List<Room> result(Map<String, Counts> byRoom) {
        return byRoom.values().stream()
                .map(c -> new Room(c.room, c.hotel, c.patients.size(), c.visits, c.emergencies, c.appointments, c.missed))
                .sorted(Comparator.comparingLong(Room::visits).reversed()
                        .thenComparing(Comparator.comparingLong(Room::emergencies).reversed())
                        .thenComparing(Room::room))
                .toList();
    }
}
