package com.resortclinic.backend.dss;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.resortclinic.backend.dss.DssEvaluation.DssAlert;


/**
 * Disease-trend and possible-cluster detection for the Monthly Statistics page (rules SUR-01 … SUR-10).
 *
 * All thresholds are EXPERIMENTAL, configurable parameters of dss_rules (the CDC manual gives no number), and the screen
 * says so. The result is only ever "possible cluster – needs investigation", never an outbreak or a cause.
 *
 *  - Episodes, not visits: the same patient and classification within 14 days = one episode (SUR-01).
 *  - Place from guest_stays, the authoritative stay record (SUR-02). One room = one household.
 *  - Household cases are counted in the hotel totals; but cases from ONE household are a household cluster (SUR-08),
 *    not a hotel cluster: SUR-05 needs cases from at least two households (this resolves SUR-05 vs test T29).
 *  - When occupancy is known for both periods, the comparison uses rates per 1,000 guest-nights only, so a fuller hotel
 *    alone does not raise a signal (resolves SUR-05 "or" vs test T31). Without occupancy, counts – marked "not adjusted".
 *  - Zero baseline: the ratio cannot be calculated; >= 3 cases with none expected is reported as such.
 *  - Fewer than 4 complete baseline weeks of data: no baseline comparison (SUR-07); SUR-06 and SUR-08 still run.
 *  - A signal is not raised again within 14 days unless the number of cases rose (SUR-09).
 */
@Service
public class SurveillanceService {

    private final DssKnowledgeBase knowledgeBase;
    private final JdbcTemplate jdbc;

    public SurveillanceService(DssKnowledgeBase knowledgeBase, JdbcTemplate jdbc) {
        this.knowledgeBase = knowledgeBase;
        this.jdbc = jdbc;
    }

    record Visit(Long patientId, LocalDateTime at, String classification, String patientType, String patientRoom) {
    }

    record Stay(Long patientId, String hotel, String room, LocalDate from, LocalDate to) {
    }

    public record Episode(Long patientId, LocalDateTime start, String classification, String hotel, String household) {
    }

    public record Row(String classification, String hotel, int currentEpisodes, int households, double baselineWeeklyMean,
                      Long currentGuestNights, Long baselineGuestNights, Double currentRate, Double baselineRate,
                      Double ratio, String comparison, String note) {
    }

    public record Signal(DssAlert alert, String classification, String hotel, String household, int cases,
                         List<Episode> lineList, List<String> checklist) {
    }

    public record Result(LocalDate asOf, LocalDate windowStart, LocalDate baselineStart, LocalDate baselineEnd,
                         boolean enoughHistory, boolean periodInProgress, List<Row> rows, List<Signal> signals,
                         List<String> notes, List<String> withheldRules, boolean demoMode, Map<String, Object> thresholds) {
    }

    @Transactional
    public Result evaluate(LocalDate asOf) {
        DssEvaluation ev = knowledgeBase.evaluation();
        DssRule caseDef = ev.rule("SUR-01");
        DssRule hotelRule = ev.rule("SUR-05");
        DssRule exposureRule = ev.rule("SUR-06");
        DssRule householdRule = ev.rule("SUR-08");
        int episodeDays = caseDef.intParam("episodeDays", 14);
        int windowDays = hotelRule.intParam("windowDays", 7);
        int minCases = hotelRule.intParam("minCases", 3);
        double ratioThreshold = hotelRule.doubleParam("ratio", 2);
        int minHouseholds = hotelRule.intParam("minHouseholds", 2);
        int baselineWeeks = ev.rule("SUR-03").intParam("baselineWeeks", 4);
        int hours = exposureRule.intParam("hours", 72);
        int minExposure = exposureRule.intParam("minCases", 2);
        int minHousehold = householdRule.intParam("minCases", 2);
        int dedupeDays = ev.rule("SUR-09").intParam("days", 14);
        List<String> classifications = new ArrayList<>();
        caseDef.parameters().path("classifications").forEach(n -> classifications.add(n.asString()));

        LocalDate windowStart = asOf.minusDays(windowDays - 1L);
        LocalDate baselineEnd = windowStart.minusDays(1);
        LocalDate baselineStart = windowStart.minusDays(7L * baselineWeeks);
        LocalDate loadFrom = baselineStart.minusDays(episodeDays);

        List<Visit> visits = visits(loadFrom, asOf, classifications);
        Map<Long, List<Stay>> stays = stays(loadFrom, asOf);
        List<Episode> episodes = episodes(visits, stays, episodeDays);

        LocalDateTime first = jdbc.queryForObject("SELECT MIN(visit_datetime) FROM encounters", LocalDateTime.class);
        boolean enoughHistory = first != null && !first.toLocalDate().isAfter(baselineStart);
        boolean inProgress = !asOf.isBefore(LocalDate.now());
        List<String> notes = new ArrayList<>();
        Map<String, Object> thresholds = new LinkedHashMap<>();
        thresholds.put("episodeDays", episodeDays);
        thresholds.put("windowDays", windowDays);
        thresholds.put("minCases", minCases);
        thresholds.put("ratio", ratioThreshold);
        thresholds.put("minHouseholds", minHouseholds);
        thresholds.put("baselineWeeks", baselineWeeks);
        thresholds.put("exposureHours", hours);
        thresholds.put("dedupeDays", dedupeDays);
        notes.add("Experimental thresholds chosen by the clinic team – not from a guideline (CDC FEM gives no number).");
        if (inProgress) notes.add("The current " + windowDays + "-day window includes today – the period is still in progress.");

        List<DssAlert> sink = new ArrayList<>();
        if (!enoughHistory) {
            ev.emit(sink, "SUR-07", null, "Insufficient historical data – fewer than " + baselineWeeks
                    + " complete weeks of visits before " + windowStart + ". No comparison with a baseline is made.", null, "history", null);
            notes.add("Insufficient historical data: no baseline comparison (possible-cluster rule SUR-05 not applied).");
        }

        // group by classification and hotel
        Map<String, List<Episode>> groups = new TreeMap<>();
        for (Episode e : episodes) groups.computeIfAbsent(e.classification() + "|" + e.hotel(), k -> new ArrayList<>()).add(e);

        List<Row> rows = new ArrayList<>();
        List<Signal> signals = new ArrayList<>();
        for (Map.Entry<String, List<Episode>> g : groups.entrySet()) {
            String classification = g.getKey().split("\\|", 2)[0];
            String hotel = g.getKey().split("\\|", 2)[1];
            List<Episode> current = g.getValue().stream().filter(e -> between(e.start().toLocalDate(), windowStart, asOf)).toList();
            List<Episode> baseline = g.getValue().stream().filter(e -> between(e.start().toLocalDate(), baselineStart, baselineEnd)).toList();
            if (current.isEmpty() && baseline.isEmpty()) continue;
            Set<String> households = current.stream().map(Episode::household).collect(Collectors.toCollection(LinkedHashSet::new));
            double mean = baseline.size() / (double) baselineWeeks;
            boolean realHotel = !hotel.equals("Outside hotels") && !hotel.equals("Staff housing");
            Long gnNow = realHotel ? guestNights(stays, hotel, windowStart, asOf) : null;
            Long gnBase = realHotel ? guestNights(stays, hotel, baselineStart, baselineEnd) : null;
            boolean occupancyKnown = gnNow != null && gnBase != null && gnNow > 0 && gnBase > 0;
            Double rateNow = occupancyKnown ? current.size() * 1000.0 / gnNow : null;
            // each rate is per 1,000 guest-nights of its own period, so the two compare directly
            Double rateBase = occupancyKnown ? baseline.size() * 1000.0 / gnBase : null;
            boolean zeroBaseline = baseline.isEmpty();
            Double ratio;
            String comparison;
            if (!enoughHistory) {
                ratio = null;
                comparison = "none (insufficient history)";
            } else if (occupancyKnown) {
                ratio = zeroBaseline ? null : rateNow / rateBase;
                comparison = "rate per 1,000 guest-nights";
            } else {
                ratio = zeroBaseline ? null : current.size() / (mean * windowDays / 7.0);
                comparison = "count (not adjusted for occupancy)";
            }
            String note = zeroBaseline && enoughHistory ? "No cases in the baseline weeks – ratio cannot be calculated." : "";
            rows.add(new Row(classification, hotel, current.size(), households.size(), round(mean), gnNow, gnBase,
                    rateNow == null ? null : round(rateNow), rateBase == null ? null : round(rateBase),
                    ratio == null ? null : round(ratio), comparison, note));

            // SUR-08 household clusters (any place except "outside": one person = one household there)
            Map<String, List<Episode>> byHousehold = current.stream().collect(Collectors.groupingBy(Episode::household, TreeMap::new, Collectors.toList()));
            if (realHotel || hotel.equals("Staff housing")) {
                for (Map.Entry<String, List<Episode>> h : byHousehold.entrySet()) {
                    if (h.getValue().size() >= minHousehold) {
                        signal(ev, signals, "SUR-08", classification, hotel, h.getKey(), h.getValue(), asOf, dedupeDays,
                                DssEvaluation.fill(householdRule.recommendation(), Map.of("room", h.getKey()))
                                        + " " + h.getValue().size() + " " + classification + " episodes in " + windowDays + " days.");
                    }
                }
            }
            if (!realHotel) continue;

            // SUR-05 possible hotel cluster
            if (enoughHistory && current.size() >= minCases) {
                boolean excess = zeroBaseline || ratio >= ratioThreshold;
                if (excess && households.size() >= minHouseholds) {
                    String why = zeroBaseline
                            ? "none in the " + baselineWeeks + " baseline weeks (ratio cannot be calculated)"
                            : String.format("%.1f x the baseline (%s)", ratio, comparison);
                    signal(ev, signals, "SUR-05", classification, hotel, null, current, asOf, dedupeDays,
                            "Possible cluster – needs investigation: " + current.size() + " " + classification + " episodes in "
                                    + hotel + " (" + households.size() + " households) in " + windowDays + " days; " + why
                                    + ". Experimental threshold (>= " + minCases + " and >= " + ratioThreshold
                                    + " x baseline). This is not an outbreak confirmation and says nothing about a cause.");
                } else if (excess && households.size() < minHouseholds) {
                    notes.add(classification + " in " + hotel + ": " + current.size()
                            + " episodes, all in one household – shown as a household cluster, not a hotel cluster.");
                }
            }

            // SUR-06 different households within 72 h
            List<Episode> sorted = current.stream().sorted(Comparator.comparing(Episode::start)).toList();
            for (int i = 0; i < sorted.size(); i++) {
                LocalDateTime end = sorted.get(i).start().plusHours(hours);
                List<Episode> span = sorted.subList(i, sorted.size()).stream().filter(e -> !e.start().isAfter(end)).toList();
                long distinctHouseholds = span.stream().map(Episode::household).distinct().count();
                if (span.size() >= minExposure && distinctHouseholds >= 2) {
                    signal(ev, signals, "SUR-06", classification, hotel, null, span, asOf, dedupeDays,
                            DssEvaluation.fill(exposureRule.recommendation(), Map.of("hotel", hotel)) + " " + span.size()
                                    + " " + classification + " episodes in " + distinctHouseholds + " rooms within " + hours + " h.");
                    break;
                }
            }
        }
        List<String> checklist = ev.usable("SUR-10") ? List.of(ev.rule("SUR-10").recommendation().split(";\\s*")) : List.of();
        List<Signal> withChecklist = signals.stream().map(s -> new Signal(s.alert(), s.classification(), s.hotel(),
                s.household(), s.cases(), s.lineList(), checklist)).toList();
        return new Result(asOf, windowStart, baselineStart, baselineEnd, enoughHistory, inProgress, rows, withChecklist,
                notes, ev.withheld(), ev.demo(), thresholds);
    }

    /** Adds the signal (if its rule may be used), applying the 14-day dedupe of SUR-09. */
    private void signal(DssEvaluation ev, List<Signal> into, String code, String classification, String hotel,
                        String household, List<Episode> cases, LocalDate asOf, int dedupeDays, String message) {
        List<DssAlert> sink = new ArrayList<>();
        DssAlert alert = ev.emit(sink, code, null, message, null, classification + " · " + (household == null ? hotel : household),
                cases.size());
        if (alert == null) return;
        String place = household == null ? hotel : hotel + " / " + household;
        if (ev.usable("SUR-09")) {
            List<Map<String, Object>> previous = jdbc.queryForList("""
                    SELECT id, cases, first_raised_on, last_raised_on FROM dss_surveillance_signals
                    WHERE rule_code = ? AND classification = ? AND place_key = ? AND last_raised_on >= ? ORDER BY id DESC""",
                    code, classification, place, asOf.minusDays(dedupeDays));
            if (!previous.isEmpty()) {
                Map<String, Object> last = previous.get(0);
                int before = ((Number) last.get("cases")).intValue();
                Object raised = last.get("first_raised_on");
                if (cases.size() > before) {
                    alert = alert.withRepeat("Cases rose from " + before + " to " + cases.size() + " since this signal was first raised on " + raised + ".", alert.severity());
                    jdbc.update("UPDATE dss_surveillance_signals SET cases = ?, last_raised_on = ? WHERE id = ?", cases.size(), asOf, last.get("id"));
                } else {
                    alert = alert.withRepeat("Already raised on " + raised + " – no new cases since.", "INFO");
                }
            } else {
                jdbc.update("""
                        INSERT INTO dss_surveillance_signals (rule_code, classification, place_key, cases, first_raised_on, last_raised_on)
                        VALUES (?, ?, ?, ?, ?, ?)""", code, classification, place, cases.size(), asOf, asOf);
            }
        }
        into.add(new Signal(alert, classification, hotel, household, cases.size(), cases, List.of()));
    }

    private List<Visit> visits(LocalDate from, LocalDate to, List<String> classifications) {
        if (classifications.isEmpty()) return List.of();
        String in = String.join(", ", Collections.nCopies(classifications.size(), "?"));
        List<Object> args = new ArrayList<>(List.of(from.atStartOfDay(), to.plusDays(1).atStartOfDay()));
        args.addAll(classifications);
        return jdbc.query("""
                SELECT e.patient_id, e.visit_datetime, c.name, p.patient_type, p.room
                FROM encounters e JOIN classifications c ON c.id = e.classification_id JOIN patients p ON p.id = e.patient_id
                WHERE e.visit_datetime >= ? AND e.visit_datetime < ? AND c.name IN (""" + in + ") ORDER BY e.visit_datetime",
                (rs, n) -> new Visit(rs.getLong(1), rs.getTimestamp(2).toLocalDateTime(), rs.getString(3), rs.getString(4),
                        rs.getString(5)), args.toArray());
    }

    private Map<Long, List<Stay>> stays(LocalDate from, LocalDate to) {
        return jdbc.query("""
                SELECT patient_id, hotel, room, arrival_date, planned_departure, checked_out_at FROM guest_stays
                WHERE arrival_date <= ? AND (checked_out_at IS NULL OR checked_out_at >= ?)""", (rs, n) -> {
            LocalDate end = rs.getTimestamp("checked_out_at") != null ? rs.getTimestamp("checked_out_at").toLocalDateTime().toLocalDate()
                    : rs.getDate("planned_departure").toLocalDate();
            return new Stay(rs.getLong("patient_id"), rs.getString("hotel"), rs.getString("room"),
                    rs.getDate("arrival_date").toLocalDate(), end);
        }, to, from.atStartOfDay()).stream().collect(Collectors.groupingBy(Stay::patientId));
    }

    /** Visits -> episodes (SUR-01), each with its place (SUR-02). */
    static List<Episode> episodes(List<Visit> visits, Map<Long, List<Stay>> stays, int episodeDays) {
        Map<String, LocalDateTime> openEpisode = new LinkedHashMap<>();
        List<Episode> out = new ArrayList<>();
        for (Visit v : visits) {
            String key = v.patientId() + "|" + v.classification();
            LocalDateTime start = openEpisode.get(key);
            if (start != null && ChronoUnit.DAYS.between(start.toLocalDate(), v.at().toLocalDate()) < episodeDays) continue;
            openEpisode.put(key, v.at());
            LocalDate day = v.at().toLocalDate();
            Stay stay = stays.getOrDefault(v.patientId(), List.of()).stream()
                    .filter(s -> !day.isBefore(s.from()) && !day.isAfter(s.to()))
                    .max(Comparator.comparing(Stay::from)).orElse(null);
            String hotel;
            String household;
            if (stay != null) {
                hotel = stay.hotel();
                household = stay.room();
            } else if ("STAFF".equals(v.patientType())) {
                hotel = "Staff housing";
                household = v.patientRoom() == null ? "staff patient " + v.patientId() : "staff room " + v.patientRoom();
            } else {
                hotel = "Outside hotels";
                household = "patient " + v.patientId();
            }
            out.add(new Episode(v.patientId(), v.at(), v.classification(), hotel, household));
        }
        return out;
    }

    /** Guest-nights of a hotel between two days (both included): every night a guest of the hotel was in a room. */
    static long guestNights(Map<Long, List<Stay>> stays, String hotel, LocalDate from, LocalDate to) {
        long nights = 0;
        for (List<Stay> list : stays.values()) {
            for (Stay s : list) {
                if (!hotel.equals(s.hotel())) continue;
                LocalDate start = s.from().isAfter(from) ? s.from() : from;
                LocalDate endExclusive = s.to().isBefore(to.plusDays(1)) ? s.to() : to.plusDays(1);
                if (endExclusive.isAfter(start)) nights += ChronoUnit.DAYS.between(start, endExclusive);
            }
        }
        return nights;
    }

    private static boolean between(LocalDate d, LocalDate from, LocalDate to) {
        return !d.isBefore(from) && !d.isAfter(to);
    }

    private static double round(double x) {
        return Math.round(x * 100) / 100.0;
    }
}
