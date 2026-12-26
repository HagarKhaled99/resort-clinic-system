package com.resortclinic.backend.medication;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
 * External medicine catalogue: RxNav / RxNorm of the U.S. National Library of Medicine (free, no key).
 * Only a medicine name is sent – never anything about a patient. Answers are kept in drug_catalog (Flyway V42).
 * A name RxNav does not know is reported as not found; it is never guessed.
 */
@Service
public class DrugCatalogService {

    public enum Status { FOUND, NOT_FOUND, UNAVAILABLE }

    /** classes: ATC code -> name, e.g. J01CA -> "Penicillins with extended spectrum". */
    public record Entry(Status status, String rxcui, String name, List<String> ingredients, Map<String, String> classes,
                        String source) {
        static Entry none(Status status) {
            return new Entry(status, null, null, List.of(), Map.of(), null);
        }
    }

    public record Suggestion(String name, String strength, String rxcui, List<String> ingredients) {
    }

    public record SearchResult(List<Suggestion> results, boolean available, String message, String source) {
    }

    private static final Logger LOG = LoggerFactory.getLogger(DrugCatalogService.class);
    private static final String SOURCE = "RxNav / RxNorm, U.S. National Library of Medicine";
    private static final int NOT_FOUND_DAYS = 7;
    private static final int MAX_RESULTS = 25;
    /** One medicine before combinations, packs (RxNorm writes them "{…} Pack") last, shorter names first. */
    static final Comparator<Suggestion> PLAIN_FIRST = Comparator.comparing((Suggestion x) -> x.name().startsWith("{"))
            .thenComparing(x -> x.name().split(" / ").length).thenComparing(x -> x.name().length()).thenComparing(Suggestion::name);
    static final Pattern STRENGTH = Pattern.compile(
            "\\d+([.,]\\d+)?\\s*(mg|mcg|µg|ug|g|ml|iu|units?|meq|%)(\\s*/\\s*\\d*([.,]\\d+)?\\s*(mg|ml|g|dose|actuation|hr|h))?(?![\\p{L}])",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern FORM = Pattern.compile("(?<![\\p{L}])(tablets?|tabs?|capsules?|caps?|syrup|suspension|solution|"
            + "injection|inj|cream|ointment|gel|drops?|inhaler|spray|vials?|ampoules?|amp|sachets?|suppository|suppositories|"
            + "eye|ear|oral|topical|film[- ]coated|extended release)(?![\\p{L}])", Pattern.CASE_INSENSITIVE);

    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final TransactionTemplate ownTransaction;
    private final boolean live;
    private final String baseUrl;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();

    public DrugCatalogService(JdbcTemplate jdbc, ObjectMapper json, PlatformTransactionManager transactions,
                              @Value("${app.drug-catalog.live:true}") boolean live,
                              @Value("${app.drug-catalog.url:https://rxnav.nlm.nih.gov/REST}") String baseUrl) {
        this.jdbc = jdbc;
        this.json = json;
        this.ownTransaction = new TransactionTemplate(transactions);
        this.ownTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.live = live;
        this.baseUrl = baseUrl;
    }

    /** "Augmentin 625 mg tablets" -> "augmentin": the name without strength, form and extra spaces. */
    public static String key(String name) {
        if (name == null) return "";
        String s = STRENGTH.matcher(name.toLowerCase(Locale.ROOT)).replaceAll(" ");
        s = FORM.matcher(s).replaceAll(" ").replaceAll("[^\\p{L}\\d/+\\- ]", " ").replaceAll("\\s+", " ");
        return s.replaceAll("\\s*([/+])\\s*", "$1").replaceAll("^[/+\\- ]+|[/+\\- ]+$", "").trim();
    }

    /** One medicine or ingredient name. Known names need no internet. */
    public Entry lookup(String name) {
        String key = key(name);
        if (key.length() < 3 || key.length() > 100) return Entry.none(Status.NOT_FOUND);
        Entry known = stored(key);
        if (known != null) return known;
        return fetchAndKeep(key, () -> rxcuiOf(key));
    }

    /** A medicine chosen from the search results, by its RxNorm id. */
    public Entry lookupId(String rxcui) {
        if (rxcui == null || !rxcui.matches("\\d{1,12}")) return Entry.none(Status.NOT_FOUND);
        List<String> keys = jdbc.queryForList("SELECT name_key FROM drug_catalog WHERE rxcui = ? AND status = 'FOUND'", String.class, rxcui);
        if (!keys.isEmpty()) return stored(keys.get(0));
        return fetchAndKeep("rxcui:" + rxcui, () -> rxcui);
    }

    /** Known generic and brand names -> their ATC codes; used to understand a written allergy ("allergic to Augmentin"). */
    public Map<String, List<String>> knownNames() {
        Map<String, List<String>> all = new LinkedHashMap<>();
        jdbc.query("SELECT name_key, classes FROM drug_catalog WHERE status = 'FOUND' AND classes IS NOT NULL", rs -> {
            all.put(rs.getString(1), List.copyOf(classes(rs.getString(2)).keySet()));
        });
        return all;
    }

    public SearchResult search(String query) {
        String key = key(query);
        if (key.length() < 3) return new SearchResult(List.of(), true, "Type at least three letters.", SOURCE);
        Map<String, Suggestion> found = new LinkedHashMap<>();
        jdbc.query("SELECT name, rxcui, ingredients FROM drug_catalog WHERE status = 'FOUND' AND name_key LIKE ? "
                + "AND name_key NOT LIKE 'rxcui:%' ORDER BY name_key", rs -> {
            found.put(rs.getString(1).toLowerCase(Locale.ROOT),
                    new Suggestion(rs.getString(1), null, rs.getString(2), split(rs.getString(3))));
        }, key + "%");
        boolean available = live;
        if (live) {
            try {
                List<Suggestion> answers = new ArrayList<>();
                for (JsonNode group : get("/drugs.json?name=" + encode(key)).path("drugGroup").path("conceptGroup")) {
                    for (JsonNode c : group.path("conceptProperties")) {
                        String name = c.path("name").asString();
                        if (name.isBlank()) continue;
                        Matcher m = STRENGTH.matcher(name);
                        answers.add(new Suggestion(name, m.find() && !m.find() ? firstStrength(name) : null, c.path("rxcui").asString(), List.of()));
                    }
                }
                answers.stream().sorted(PLAIN_FIRST).limit(MAX_RESULTS)
                        .forEach(x -> found.putIfAbsent(x.name().toLowerCase(Locale.ROOT), x));
            } catch (Exception e) {
                available = false;
                LOG.warn("Medicine catalogue search not available: {}", e.getClass().getSimpleName());
            }
        }
        String message = !available ? "The external catalogue does not answer now – only stored names are searched."
                : found.isEmpty() ? "Not in the catalogue (it lists U.S. names). Type the medicine and its active ingredient by hand." : null;
        return new SearchResult(List.copyOf(found.values()), available, message, SOURCE);
    }

    private static String firstStrength(String name) {
        Matcher m = STRENGTH.matcher(name);
        return m.find() ? m.group().trim() : null;
    }

    // ---------- stored answers ----------

    private Entry stored(String key) {
        return jdbc.query("SELECT * FROM drug_catalog WHERE name_key = ?", (rs, n) -> {
            if ("NOT_FOUND".equals(rs.getString("status"))) {
                boolean old = rs.getDate("retrieved_on").toLocalDate().isBefore(LocalDate.now().minusDays(NOT_FOUND_DAYS));
                return old && live ? null : Entry.none(Status.NOT_FOUND);
            }
            return new Entry(Status.FOUND, rs.getString("rxcui"), rs.getString("name"), split(rs.getString("ingredients")),
                    classes(rs.getString("classes")), rs.getString("source_version"));
        }, key).stream().filter(java.util.Objects::nonNull).findFirst().orElse(null);
    }

    private interface IdSource {
        String rxcui() throws Exception;
    }

    private Entry fetchAndKeep(String key, IdSource id) {
        if (!live) return Entry.none(Status.UNAVAILABLE);
        Entry entry;
        try {
            entry = fetch(id.rxcui());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Entry.none(Status.UNAVAILABLE);
        } catch (Exception e) {
            LOG.warn("Medicine catalogue not available: {}", e.getClass().getSimpleName());
            return Entry.none(Status.UNAVAILABLE);
        }
        try {
            ownTransaction.executeWithoutResult(tx -> keep(key, entry));
        } catch (DataAccessException e) {
            LOG.info("Medicine {} was stored by another request.", key);
        }
        return entry;
    }

    private void keep(String key, Entry e) {
        jdbc.update("DELETE FROM drug_catalog WHERE name_key = ?", key);
        jdbc.update("INSERT INTO drug_catalog (name_key, status, rxcui, name, ingredients, classes, retrieved_on, source_version) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)", key, e.status().name(), e.rxcui(), e.name(),
                e.ingredients().isEmpty() ? null : String.join("|", e.ingredients()),
                e.classes().isEmpty() ? null : String.join("|", e.classes().entrySet().stream().map(c -> c.getKey() + " " + c.getValue()).toList()),
                java.sql.Date.valueOf(LocalDate.now()), e.source() == null ? "RxNav" : e.source());
    }

    // ---------- RxNav ----------

    private String rxcuiOf(String key) throws Exception {
        return get("/rxcui.json?search=2&name=" + encode(key)).path("idGroup").path("rxnormId").path(0).asString("");
    }

    private Entry fetch(String rxcui) throws Exception {
        if (rxcui == null || rxcui.isBlank()) return Entry.none(Status.NOT_FOUND);
        JsonNode properties = get("/rxcui/" + rxcui + "/properties.json").path("properties");
        String name = properties.path("name").asString("");
        if (name.isBlank()) return Entry.none(Status.NOT_FOUND);
        Map<String, String> ingredients = new TreeMap<>();   // name -> id
        for (JsonNode group : get("/rxcui/" + rxcui + "/related.json?tty=IN").path("relatedGroup").path("conceptGroup")) {
            for (JsonNode c : group.path("conceptProperties")) {
                ingredients.put(c.path("name").asString().toLowerCase(Locale.ROOT), c.path("rxcui").asString());
            }
        }
        if (ingredients.isEmpty() && "IN".equals(properties.path("tty").asString(""))) ingredients.put(name.toLowerCase(Locale.ROOT), rxcui);
        if (ingredients.isEmpty()) return Entry.none(Status.NOT_FOUND);   // a name without a known ingredient helps nobody
        Map<String, String> classes = new TreeMap<>();
        for (String id : new TreeSet<>(ingredients.values())) {
            for (JsonNode c : get("/rxclass/class/byRxcui.json?relaSource=ATC&rxcui=" + id).path("rxclassDrugInfoList").path("rxclassDrugInfo")) {
                if (!id.equals(c.path("minConcept").path("rxcui").asString(""))) continue;   // classes of combinations are not this ingredient's
                classes.put(c.path("rxclassMinConceptItem").path("classId").asString(), c.path("rxclassMinConceptItem").path("className").asString());
            }
        }
        return new Entry(Status.FOUND, rxcui, name, List.copyOf(ingredients.keySet()), classes, "RxNorm, looked up " + LocalDate.now());
    }

    private JsonNode get(String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + path)).timeout(Duration.ofSeconds(4))
                .header("Accept", "application/json").header("User-Agent", "clinic-app/1.0").GET().build();
        HttpResponse<String> answer = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (answer.statusCode() != 200) throw new java.io.IOException("HTTP " + answer.statusCode());
        return json.readTree(answer.body());
    }

    private static String encode(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    private static List<String> split(String s) {
        return s == null || s.isBlank() ? List.of() : Arrays.stream(s.split("\\|")).toList();
    }

    private static Map<String, String> classes(String s) {
        Map<String, String> all = new TreeMap<>();
        for (String c : new ArrayList<>(split(s))) {
            int space = c.indexOf(' ');
            if (space > 0) all.put(c.substring(0, space), c.substring(space + 1));
        }
        return all;
    }
}
