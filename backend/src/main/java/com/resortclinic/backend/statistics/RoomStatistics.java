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
}
