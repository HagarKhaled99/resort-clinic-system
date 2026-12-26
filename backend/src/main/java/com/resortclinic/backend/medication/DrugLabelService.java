package com.resortclinic.backend.medication;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Warnings of the official U.S. product label for a medicine outside the stock: openFDA (free, no key, public domain).
 * Only the name of an active ingredient and the route are sent – never anything about a patient. Kept in drug_label_texts (V46).
 */
@Service
public class DrugLabelService {

    public enum Status { FOUND, NOT_FOUND, UNAVAILABLE }

    public record LabelText(Status status, String title, String setId, String date, String contraindications, String boxedWarning,
                            String interactions) {
        static LabelText none(Status status) {
            return new LabelText(status, null, null, null, "", "", "");
        }
    }

    private static final Logger LOG = LoggerFactory.getLogger(DrugLabelService.class);
    private static final int KEEP_DAYS = 90;
    private static final int NOT_FOUND_DAYS = 7;
    /** The clinic's routes -> the words of openFDA. A route that is not listed is not sent. */
    private static final Map<String, List<String>> ROUTES = Map.of(
            "ORAL", List.of("ORAL"), "OPHTHALMIC", List.of("OPHTHALMIC"), "OTIC", List.of("AURICULAR (OTIC)"),
            "TOPICAL", List.of("TOPICAL", "CUTANEOUS"), "INHALATION", List.of("RESPIRATORY (INHALATION)"),
            "PARENTERAL", List.of("INTRAVENOUS", "INTRAMUSCULAR", "SUBCUTANEOUS"));

    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final TransactionTemplate ownTransaction;
    private final boolean live;
    private final String baseUrl;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();

    public DrugLabelService(JdbcTemplate jdbc, ObjectMapper json, PlatformTransactionManager transactions,
                            @Value("${app.drug-labels.live:true}") boolean live,
                            @Value("${app.drug-labels.url:https://api.fda.gov/drug/label.json}") String baseUrl) {
        this.jdbc = jdbc;
        this.json = json;
        this.ownTransaction = new TransactionTemplate(transactions);
        this.ownTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.live = live;
        this.baseUrl = baseUrl;
    }

    /** The label of one active ingredient, for the route when it is known. */
    public LabelText lookup(String ingredient, String route) {
        String name = ingredient == null ? "" : ingredient.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\d\\- ]", " ").replaceAll("\\s+", " ").trim();
        if (name.length() < 3 || name.length() > 200) return LabelText.none(Status.NOT_FOUND);
        String usedRoute = route != null && ROUTES.containsKey(route) ? route : "ANY";
        String key = name + "|" + usedRoute;
        LabelText old = stored(key, false);
        if (old != null) return old;
        if (!live) return LabelText.none(Status.UNAVAILABLE);
        LabelText label;
        try {
            label = fetch(name, usedRoute);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return LabelText.none(Status.UNAVAILABLE);
        } catch (Exception e) {
            LOG.warn("Product labels not available: {}", e.getClass().getSimpleName());
            LabelText outdated = stored(key, true);   // better an older label than none; its date is shown
            return outdated != null ? outdated : LabelText.none(Status.UNAVAILABLE);
        }
        try {
            ownTransaction.executeWithoutResult(tx -> keep(key, label));
        } catch (DataAccessException e) {
            LOG.info("Label of {} was stored by another request.", key);
        }
        return label;
    }

    private LabelText stored(String key, boolean evenOld) {
        return jdbc.query("SELECT * FROM drug_label_texts WHERE label_key = ?", (rs, n) -> {
            Status status = Status.valueOf(rs.getString("status"));
            int days = status == Status.FOUND ? KEEP_DAYS : NOT_FOUND_DAYS;
            if (live && !evenOld && rs.getDate("retrieved_on").toLocalDate().isBefore(LocalDate.now().minusDays(days))) return null;
            return new LabelText(status, rs.getString("title"), rs.getString("setid"), rs.getString("label_date"),
                    text(rs.getString("contraindications")), text(rs.getString("boxed_warning")), text(rs.getString("interactions")));
        }, key).stream().filter(java.util.Objects::nonNull).findFirst().orElse(null);
    }

    private void keep(String key, LabelText l) {
        jdbc.update("DELETE FROM drug_label_texts WHERE label_key = ?", key);
        jdbc.update("INSERT INTO drug_label_texts (label_key, status, title, setid, label_date, contraindications, boxed_warning, interactions, "
                        + "retrieved_on) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)", key, l.status().name(), l.title(), l.setId(), l.date(),
                l.contraindications(), l.boxedWarning(), l.interactions(), java.sql.Date.valueOf(LocalDate.now()));
    }

    private LabelText fetch(String name, String route) throws Exception {
        String search = "openfda.generic_name:\"" + name + "\" AND (_exists_:drug_interactions OR _exists_:contraindications)";
        if (!route.equals("ANY")) {
            search += " AND (" + String.join(" OR ", ROUTES.get(route).stream().map(r -> "openfda.route:\"" + r + "\"").toList()) + ")";
        }
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "?sort=effective_time:desc&limit=5&search="
                        + URLEncoder.encode(search, StandardCharsets.UTF_8))).timeout(Duration.ofSeconds(6))
                .header("Accept", "application/json").header("User-Agent", "clinic-app/1.0").GET().build();
        HttpResponse<String> answer = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (answer.statusCode() == 404) return LabelText.none(Status.NOT_FOUND);
        if (answer.statusCode() != 200) throw new java.io.IOException("HTTP " + answer.statusCode());
        return choose(json.readTree(answer.body()).path("results"), route);
    }

    /** The newest label with this ingredient alone; without a known route the oral one first. */
    static LabelText choose(JsonNode results, String route) {
        JsonNode best = null;
        int bestScore = -1;
        for (JsonNode r : results) {
            int score = (r.path("openfda").path("substance_name").size() == 1 ? 2 : 0) + (route.equals("ANY") && routes(r).contains("ORAL") ? 1 : 0);
            if (score > bestScore) {
                best = r;
                bestScore = score;
            }
        }
        if (best == null) return LabelText.none(Status.NOT_FOUND);
        String date = best.path("effective_time").asString("");
        if (date.matches("\\d{8}")) date = date.substring(0, 4) + "-" + date.substring(4, 6) + "-" + date.substring(6);
        String title = String.join(", ", strings(best.path("openfda").path("generic_name"))) + " (" + String.join(", ", routes(best)).toLowerCase(Locale.ROOT) + ")";
        return new LabelText(Status.FOUND, title.length() > 500 ? title.substring(0, 500) : title, best.path("set_id").asString(""), date,
                section(best, "contraindications"), section(best, "boxed_warning"), section(best, "drug_interactions"));
    }

    private static Set<String> routes(JsonNode r) {
        return new java.util.LinkedHashSet<>(strings(r.path("openfda").path("route")));
    }

    private static List<String> strings(JsonNode list) {
        List<String> all = new java.util.ArrayList<>();
        for (JsonNode n : list) all.add(n.asString());
        return all;
    }

    private static String section(JsonNode r, String name) {
        return String.join(" ", strings(r.path(name)));
    }

    private static String text(String s) {
        return s == null ? "" : s;
    }
}
