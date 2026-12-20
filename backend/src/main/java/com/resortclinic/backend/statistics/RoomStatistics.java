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
 * Statistics per hotel room for a month (owner: Hagar; feedback Dec 2026: "individual statistics for each room").
 * A room's figures are what happened to the guests WHILE they stayed in that room: every visit, emergency report and
 * appointment is counted for the stay (guest_stays) that covers its date – a guest who moved rooms or came back later
 * is counted in the right room each time.
 * Counts only, never a diagnosis or a name: a room is often one family, so anything more would identify a guest.
 */
@Service
public class RoomStatistics {

    public record Room(String room, String hotel, long guests, long clinicPatients, long visits, long emergencies,
                       long appointments, long missed) {

        /** Somebody in this room used the clinic this month (a visit, an emergency, an appointment or the portal). */
        public boolean usedClinic() {
            return clinicPatients + visits + emergencies + appointments > 0;
        }

        /**
         * The clinic's view (user decision, Dec 2026): a hotel guest is not the clinic's business until they use the
         * clinic – so the doctor sees only rooms with clinic activity and not how many hotel guests stayed there.
         */
        public Room forClinic() {
            return new Room(room, hotel, 0, clinicPatients, visits, emergencies, appointments, missed);
        }
    }

    private record Stay(String room, String hotel, Long patientId, LocalDate from, LocalDate to) {
    }

    private static final class Counts {
        final String room;
        final String hotel;
        long guests;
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

    /** Every room with a guest during the month (hotel = only that hotel's rooms; null = all hotels). */
    public List<Room> rooms(YearMonth ym, String hotel) {
        Date from = Date.valueOf(ym.atDay(1));
        Date to = Date.valueOf(ym.plusMonths(1).atDay(1));
        String until = "COALESCE(CAST(checked_out_at AS DATE), planned_departure)";
        List<Object> args = new ArrayList<>(List.of(to, from));
        String sql = "SELECT room, hotel, patient_id, arrival_date, " + until + " AS until_date FROM guest_stays"
                + " WHERE arrival_date < ? AND " + until + " >= ?";
        if (hotel != null) {
            sql += " AND hotel = ?";
            args.add(hotel);
        }
        List<Stay> stays = jdbc.query(sql + " ORDER BY room, arrival_date", (rs, i) -> new Stay(
                rs.getString("room"), rs.getString("hotel"), rs.getObject("patient_id") == null ? null : rs.getLong("patient_id"),
                rs.getDate("arrival_date").toLocalDate(), rs.getDate("until_date").toLocalDate()), args.toArray());

        Map<String, Counts> byRoom = new LinkedHashMap<>();
        Map<Long, List<Stay>> byPatient = new LinkedHashMap<>();
        for (Stay s : stays) {
            Counts c = byRoom.computeIfAbsent(s.room(), r -> new Counts(r, s.hotel()));
            c.guests++;
            if (s.patientId() != null) {
                c.patients.add(s.patientId());
                byPatient.computeIfAbsent(s.patientId(), p -> new ArrayList<>()).add(s);
            }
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
                        + " WHERE status <> 'DECLINED' AND appointment_date >= ? AND appointment_date < ?",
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
                .map(c -> new Room(c.room, c.hotel, c.guests, c.patients.size(), c.visits, c.emergencies, c.appointments, c.missed))
                .sorted(Comparator.comparingLong(Room::visits).reversed()
                        .thenComparing(Comparator.comparingLong(Room::emergencies).reversed())
                        .thenComparing(Room::room))
                .toList();
    }
}
