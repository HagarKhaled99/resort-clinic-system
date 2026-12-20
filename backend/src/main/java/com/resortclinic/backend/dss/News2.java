package com.resortclinic.backend.dss;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import tools.jackson.databind.JsonNode;

/**
 * NEWS2 sub-scores and total (RCP 2017, Chart 1 – checked against the chart on 2026-12-15). The bands come from the
 * parameters of rule CDS-01, the plausibility limits from CDS-10 – this class holds no clinical numbers of its own.
 *
 * Incomplete measurements (RCP additional guidance, March 2020): the score is still calculated from the recorded
 * parameters and marked INCOMPLETE. Every sub-score is 0 or more, so the true total can only be higher: an incomplete
 * total that already reaches a threshold still triggers it, and a single parameter scoring 3 always triggers.
 *
 * SpO2: Scale 1 unless the doctor explicitly selected Scale 2 (never chosen from a diagnosis text, RCP rec. 25).
 */
public final class News2 {

    public static final List<String> PARAMETERS = List.of("rr", "spo2", "air", "sbp", "pulse", "consciousness", "temp");

    public record Input(Integer respiratoryRate, Integer spo2, Boolean onOxygen, Integer systolic, Integer pulse,
                        String consciousness, BigDecimal temperature, Integer spo2Scale, Set<String> unobtainable) {
    }

    /** status: SCORED, MISSING (not recorded), UNOBTAINABLE (despite equipment), IMPOSSIBLE (outside possible range). */
    public record Part(String parameter, String label, String value, Integer score, String status) {
    }

    public record Result(List<Part> parts, int total, boolean complete, List<String> missing, List<Part> redScores,
                         List<Part> unobtainable, List<Part> impossible, int scale) {
    }

    private News2() {
    }

    public static String label(String parameter) {
        return switch (parameter) {
            case "rr" -> "Respiration rate";
            case "spo2" -> "SpO2";
            case "air" -> "Air or oxygen";
            case "sbp" -> "Systolic BP";
            case "pulse" -> "Pulse";
            case "consciousness" -> "Consciousness";
            case "temp" -> "Temperature";
            default -> parameter;
        };
    }

    public static Result score(Input in, JsonNode bands, JsonNode limits) {
        Set<String> unobtainable = in.unobtainable() == null ? Set.of() : in.unobtainable();
        int scale = in.spo2Scale() != null && in.spo2Scale() == 2 ? 2 : 1;
        List<Part> parts = new ArrayList<>();

        parts.add(number("rr", in.respiratoryRate() == null ? null : BigDecimal.valueOf(in.respiratoryRate()), "/min",
                bands.get("rr"), limits, unobtainable));
        String spo2Bands = scale == 1 ? "spo2Scale1" : Boolean.TRUE.equals(in.onOxygen()) ? "spo2Scale2Oxygen" : "spo2Scale2Air";
        parts.add(number("spo2", in.spo2() == null ? null : BigDecimal.valueOf(in.spo2()), "%", bands.get(spo2Bands), limits,
                unobtainable));
        parts.add(in.onOxygen() == null
                ? new Part("air", label("air"), null, null, "MISSING")
                : new Part("air", label("air"), in.onOxygen() ? "Oxygen" : "Air", in.onOxygen() ? bands.get("oxygenScore").asInt() : 0, "SCORED"));
        parts.add(number("sbp", in.systolic() == null ? null : BigDecimal.valueOf(in.systolic()), "mmHg", bands.get("sbp"), limits,
                unobtainable));
        parts.add(number("pulse", in.pulse() == null ? null : BigDecimal.valueOf(in.pulse()), "/min", bands.get("pulse"), limits,
                unobtainable));
        if (unobtainable.contains("consciousness")) {
            parts.add(new Part("consciousness", label("consciousness"), null, null, "UNOBTAINABLE"));
        } else if (in.consciousness() == null || in.consciousness().isBlank()) {
            parts.add(new Part("consciousness", label("consciousness"), null, null, "MISSING"));
        } else {
            String c = in.consciousness().trim().toUpperCase();
            parts.add(new Part("consciousness", label("consciousness"), c.equals("A") ? "Alert" : c + " (new confusion, voice, pain or unresponsive)",
                    c.equals("A") ? 0 : bands.get("cvpuScore").asInt(), "SCORED"));
        }
        BigDecimal temp = in.temperature() == null ? null : in.temperature().setScale(1, RoundingMode.HALF_UP);
        parts.add(number("temp", temp, "°C", bands.get("temp"), limits, unobtainable));

        int total = parts.stream().filter(p -> p.score() != null).mapToInt(Part::score).sum();
        List<String> missing = parts.stream().filter(p -> p.score() == null).map(Part::label).toList();
        return new Result(parts, total, missing.isEmpty(), missing,
                parts.stream().filter(p -> p.score() != null && p.score() == 3).toList(),
                parts.stream().filter(p -> "UNOBTAINABLE".equals(p.status())).toList(),
                parts.stream().filter(p -> "IMPOSSIBLE".equals(p.status())).toList(), scale);
    }

    /** Nothing recorded at all: no score and no NEWS2 alerts. */
    public static boolean nothingRecorded(Input in) {
        return in.respiratoryRate() == null && in.spo2() == null && in.systolic() == null && in.pulse() == null
                && (in.consciousness() == null || in.consciousness().isBlank()) && in.temperature() == null;
    }

    private static Part number(String parameter, BigDecimal value, String unit, JsonNode bands, JsonNode limits,
                               Set<String> unobtainable) {
        if (unobtainable.contains(parameter)) return new Part(parameter, label(parameter), null, null, "UNOBTAINABLE");
        if (value == null) return new Part(parameter, label(parameter), null, null, "MISSING");
        String shown = value.stripTrailingZeros().toPlainString() + " " + unit;
        JsonNode range = limits == null ? null : limits.get(parameter);
        if (range != null && (value.compareTo(range.get(0).decimalValue()) < 0 || value.compareTo(range.get(1).decimalValue()) > 0)) {
            return new Part(parameter, label(parameter), shown, null, "IMPOSSIBLE");
        }
        for (JsonNode band : bands) {
            JsonNode low = band.get(0);
            JsonNode high = band.get(1);
            boolean aboveLow = low.isNull() || value.compareTo(low.decimalValue()) >= 0;
            boolean belowHigh = high.isNull() || value.compareTo(high.decimalValue()) <= 0;
            if (aboveLow && belowHigh) return new Part(parameter, label(parameter), shown, band.get(2).asInt(), "SCORED");
        }
        // between two bands (e.g. 35.05 is rounded first, so this only happens with badly written parameters)
        return new Part(parameter, label(parameter), shown, null, "IMPOSSIBLE");
    }
}
