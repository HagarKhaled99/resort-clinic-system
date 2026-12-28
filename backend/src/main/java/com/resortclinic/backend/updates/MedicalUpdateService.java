package com.resortclinic.backend.updates;

import java.io.StringReader;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.Date;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.xml.parsers.DocumentBuilderFactory;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * "Medical Updates": headlines of public health agencies and new publications in PubMed, each with a link to the original.
 * Reading material for the doctor. It has no connection to dss_rules: nothing here changes the decision support.
 * Outbreaks and medicine safety come first. Of the event feeds only conferences are kept: the rest are meetings and online
 * workshops for the pharmaceutical industry, of no use to a resort doctor.
 * Nothing about the clinic or a patient is sent. When a source does not answer, the stored headlines stay and the page says
 * since when.
 */
@Service
public class MedicalUpdateService {

    /** kind: RSS, WHO or PUBMED. PubMed: the address is the search text. */
    record Source(String key, String name, String kind, String type, String specialty, String address) {
    }

    private static final String WHO = "?$orderby=PublicationDateAndTime%20desc&$select=Title,PublicationDateAndTime,ItemDefaultUrl&$top=30";

    static final List<Source> SOURCES = List.of(
            new Source("WHO_NEWS", "World Health Organization", "WHO", "NEWS", "Public health", "https://www.who.int/api/news/newsitems" + WHO),
            new Source("WHO_OUTBREAKS", "WHO Disease Outbreak News", "WHO", "NEWS", "Infectious diseases", "https://www.who.int/api/news/diseaseoutbreaknews" + WHO),
            new Source("ECDC_NEWS", "European Centre for Disease Prevention and Control", "RSS", "NEWS", "Infectious diseases", "https://www.ecdc.europa.eu/en/taxonomy/term/1307/feed"),
            new Source("ECDC_EVENTS", "European Centre for Disease Prevention and Control", "RSS", "EVENT", "Infectious diseases", "https://www.ecdc.europa.eu/en/taxonomy/term/1319/feed"),
            new Source("EMA_NEWS", "European Medicines Agency", "RSS", "NEWS", "Medicines safety", "https://www.ema.europa.eu/en/news.xml"),
            new Source("EMA_EVENTS", "European Medicines Agency", "RSS", "EVENT", "Medicines safety", "https://www.ema.europa.eu/en/events.xml"),
            new Source("FDA_MEDWATCH", "FDA MedWatch", "RSS", "NEWS", "Medicines safety", "https://www.fda.gov/about-fda/contact-fda/stay-informed/rss-feeds/medwatch/rss.xml"),
            new Source("PUBMED_TRAVEL", "PubMed", "PUBMED", "RESEARCH", "Travel medicine", "travel medicine[MeSH Terms] OR travel-related illness[MeSH Terms]"),
            new Source("PUBMED_EMERGENCY", "PubMed", "PUBMED", "RESEARCH", "Emergency medicine", "emergency medicine[MeSH Terms] OR heat stroke[MeSH Terms] OR anaphylaxis[MeSH Terms]"),
            new Source("PUBMED_PRIMARY", "PubMed", "PUBMED", "RESEARCH", "General practice", "general practice[MeSH Terms] AND hasabstract"));

    public record Update(Long id, String type, String title, String url, LocalDate date, String source, String specialty) {
    }

    /** state: OK (last try worked), UNAVAILABLE (last try failed; stored headlines are shown) or NEVER (not loaded yet). */
    public record SourceState(String key, String name, String specialty, String type, String state, LocalDateTime lastSuccess) {
    }

    public record Page(List<Update> updates, int total, List<String> specialties, List<SourceState> sources, LocalDateTime lastSuccess) {
    }

    private record Item(String type, String title, String url, LocalDate date, String source) {
    }

    private static final Logger LOG = LoggerFactory.getLogger(MedicalUpdateService.class);
    private static final Pattern EVENT_DAY = Pattern.compile("from (\\d{1,2}) (\\p{L}+) (\\d{4})");
    private static final int MINUTES_BETWEEN_TRIES = 15;
    private static final int DAYS_FIRST = 60;
    /** Outbreaks, then medicine safety (both of the last weeks), then the rest; conferences, often in the future, at the end. */
    private static final String ORDER = " ORDER BY CASE WHEN content_type = 'CONFERENCE' THEN 3"
            + " WHEN content_type = 'NEWS' AND specialty = 'Infectious diseases' AND published_on >= ? THEN 0"
            + " WHEN content_type = 'NEWS' AND specialty = 'Medicines safety' AND published_on >= ? THEN 1"
            + " ELSE 2 END, published_on DESC, id DESC LIMIT 100";

    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final boolean live;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(6))
            .followRedirects(HttpClient.Redirect.NORMAL).build();

    public MedicalUpdateService(JdbcTemplate jdbc, ObjectMapper json, @Value("${app.medical-updates.live:true}") boolean live) {
        this.jdbc = jdbc;
        this.json = json;
        this.live = live;
    }

    public Page list(String q, String specialty, String type, LocalDate from, LocalDate to) {
        StringBuilder where = new StringBuilder(" WHERE content_type <> 'EVENT'"); // workshops stored before
        List<Object> args = new ArrayList<>();
        if (q != null && !q.isBlank()) {
            for (String word : q.trim().toLowerCase(Locale.ROOT).split("\\s+")) {
                where.append(" AND LOWER(title) LIKE ? ESCAPE '!'");
                args.add("%" + word.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%");
            }
        }
        if (specialty != null && !specialty.isBlank()) { where.append(" AND specialty = ?"); args.add(specialty); }
        if (type != null && !type.isBlank()) { where.append(" AND content_type = ?"); args.add(type); }
        if (from != null) { where.append(" AND published_on >= ?"); args.add(Date.valueOf(from)); }
        if (to != null) { where.append(" AND published_on <= ?"); args.add(Date.valueOf(to)); }
        Integer total = jdbc.queryForObject("SELECT COUNT(*) FROM medical_updates" + where, Integer.class, args.toArray());
        Date recent = Date.valueOf(LocalDate.now().minusDays(DAYS_FIRST));
        args.add(recent);
        args.add(recent);
        List<Update> updates = jdbc.query("SELECT * FROM medical_updates" + where + ORDER,
                (rs, n) -> new Update(rs.getLong("id"), rs.getString("content_type"), rs.getString("title"), rs.getString("url"),
                        rs.getDate("published_on") == null ? null : rs.getDate("published_on").toLocalDate(), rs.getString("source_name"),
                        rs.getString("specialty")), args.toArray());
        List<SourceState> states = SOURCES.stream().map(this::state).toList();
        return new Page(updates, total == null ? 0 : total, SOURCES.stream().map(Source::specialty).distinct().sorted().toList(), states,
                states.stream().map(SourceState::lastSuccess).filter(java.util.Objects::nonNull).max(LocalDateTime::compareTo).orElse(null));
    }

    private SourceState state(Source s) {
        return jdbc.query("SELECT last_success, last_error FROM medical_update_sources WHERE source_key = ?", (rs, n) -> {
            LocalDateTime success = rs.getTimestamp(1) == null ? null : rs.getTimestamp(1).toLocalDateTime();
            return new SourceState(s.key(), s.name(), s.specialty(), s.type(), rs.getString(2) == null ? "OK" : "UNAVAILABLE", success);
        }, s.key()).stream().findFirst().orElse(new SourceState(s.key(), s.name(), s.specialty(), s.type(), "NEVER", null));
    }

    /** Asks every source that was not asked in the last minutes. PubMed allows three requests a second: one after the other. */
    public void refresh() {
        if (!live) return;
        LocalDateTime limit = LocalDateTime.now().minusMinutes(MINUTES_BETWEEN_TRIES);
        List<Source> due = SOURCES.stream().filter(s -> jdbc.queryForList(
                "SELECT 1 FROM medical_update_sources WHERE source_key = ? AND last_try > ?", Integer.class, s.key(), limit).isEmpty()).toList();
        try (ExecutorService pool = Executors.newFixedThreadPool(3)) {
            List<Future<?>> running = new ArrayList<>();
            for (Source s : due) if (!s.kind().equals("PUBMED")) running.add(pool.submit(() -> load(s)));
            running.add(pool.submit(() -> due.stream().filter(s -> s.kind().equals("PUBMED")).forEach(this::load)));
            for (Future<?> f : running) {
                try {
                    f.get();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                } catch (java.util.concurrent.ExecutionException e) {
                    LOG.warn("Medical updates: {}", e.getCause().getClass().getSimpleName());
                }
            }
        }
    }

    private void load(Source s) {
        String error = null;
        try {
            List<Item> items = switch (s.kind()) {
                case "WHO" -> who(s, json.readTree(get(s.address())));
                case "RSS" -> rss(s, get(s.address()));
                default -> pubMed(s);
            };
            items.forEach(i -> keep(s, i));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            error = "interrupted";
        } catch (Exception e) {
            error = e.getClass().getSimpleName();
            LOG.warn("Medical updates: {} does not answer ({})", s.key(), error);
        }
        LocalDateTime now = LocalDateTime.now();
        if (jdbc.update("UPDATE medical_update_sources SET last_try = ?, last_success = COALESCE(?, last_success), last_error = ? WHERE source_key = ?",
                now, error == null ? java.sql.Timestamp.valueOf(now) : null, error, s.key()) == 0) {
            jdbc.update("INSERT INTO medical_update_sources (source_key, last_try, last_success, last_error) VALUES (?, ?, ?, ?)", s.key(), now,
                    error == null ? java.sql.Timestamp.valueOf(now) : null, error);
        }
    }

    private void keep(Source s, Item i) {
        if (i.title().isBlank() || i.date() == null || !i.url().startsWith("https://") || i.url().length() > 700
                || i.date().isBefore(LocalDate.now().minusYears(1))) return;   // the event feed also lists events of 2018
        String title = i.title().length() > 500 ? i.title().substring(0, 497) + "…" : i.title();
        try {
            if (jdbc.update("UPDATE medical_updates SET title = ?, published_on = ? WHERE url = ?", title, Date.valueOf(i.date()), i.url()) == 0) {
                jdbc.update("INSERT INTO medical_updates (source_key, content_type, title, url, published_on, source_name, specialty) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?)", s.key(), i.type(), title, i.url(), Date.valueOf(i.date()), i.source(), s.specialty());
            }
        } catch (DuplicateKeyException e) {
            LOG.debug("Already stored by another source.");
        }
    }

    // ---------- the three formats ----------

    static List<Item> who(Source s, JsonNode answer) {
        List<Item> items = new ArrayList<>();
        String page = s.key().equals("WHO_OUTBREAKS") ? "https://www.who.int/emergencies/disease-outbreak-news/item" : "https://www.who.int/news/item";
        for (JsonNode n : answer.path("value")) {
            items.add(new Item(s.type(), n.path("Title").asString("").trim(), page + n.path("ItemDefaultUrl").asString(""),
                    OffsetDateTime.parse(n.path("PublicationDateAndTime").asString()).toLocalDate(), s.name()));
        }
        return items;
    }

    static List<Item> rss(Source s, String xml) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);   // no outside entities
        factory.setExpandEntityReferences(false);
        NodeList nodes = factory.newDocumentBuilder().parse(new InputSource(new StringReader(xml.trim()))).getElementsByTagName("item");
        List<Item> items = new ArrayList<>();
        for (int i = 0; i < nodes.getLength(); i++) {
            Element e = (Element) nodes.item(i);
            String title = text(e, "title");
            LocalDate date = s.type().equals("EVENT") ? eventDay(title) : null;
            if (date == null) date = rssDay(text(e, "pubDate"));
            boolean conference = title.toLowerCase(Locale.ROOT).matches(".*\\b(conference|congress|symposium)\\b.*");
            if (s.type().equals("EVENT") && !conference) continue;
            items.add(new Item(conference && s.type().equals("EVENT") ? "CONFERENCE" : s.type(), title,
                    text(e, "link").replaceFirst("^http://", "https://"), date, s.name()));
        }
        return items;
    }

    private static String text(Element e, String tag) {
        NodeList n = e.getElementsByTagName(tag);
        return n.getLength() == 0 ? "" : n.item(0).getTextContent().replaceAll("\\s+", " ").trim();
    }

    /** "Wed, 16 Dec 2026 17:59:42 +0100" (the FDA writes EST) – only the day is used. */
    static LocalDate rssDay(String text) {
        Matcher m = Pattern.compile("(\\d{1,2}) (\\p{L}{3})\\p{L}* (\\d{4})").matcher(text);
        return m.find() ? day(m.group(1), m.group(2), m.group(3)) : null;
    }

    static LocalDate eventDay(String title) {
        Matcher m = EVENT_DAY.matcher(title);
        return m.find() ? day(m.group(1), m.group(2), m.group(3)) : null;
    }

    private static LocalDate day(String d, String month, String year) {
        int m = "janfebmaraprmayjunjulaugsepoctnovdec".indexOf(month.substring(0, Math.min(3, month.length())).toLowerCase(Locale.ROOT));
        return m < 0 || m % 3 != 0 ? null : LocalDate.of(Integer.parseInt(year), m / 3 + 1, Integer.parseInt(d));
    }

    private List<Item> pubMed(Source s) throws Exception {
        String base = "https://eutils.ncbi.nlm.nih.gov/entrez/eutils/";
        JsonNode ids = json.readTree(get(base + "esearch.fcgi?db=pubmed&retmode=json&retmax=25&sort=pub_date&term="
                + URLEncoder.encode("(" + s.address() + ") AND \"last 180 days\"[edat]", StandardCharsets.UTF_8))).path("esearchresult").path("idlist");
        List<String> list = new ArrayList<>();
        ids.forEach(n -> list.add(n.asString()));
        Thread.sleep(400);
        if (list.isEmpty()) return List.of();
        JsonNode result = json.readTree(get(base + "esummary.fcgi?db=pubmed&retmode=json&id=" + String.join(",", list))).path("result");
        Thread.sleep(400);
        return list.stream().map(id -> pubMedItem(id, result.path(id))).toList();
    }

    /** "2026/12/20 00:00" */
    private static LocalDate slashDay(String text) {
        String[] d = text.split("[/ ]");
        return d.length < 3 ? null : LocalDate.of(Integer.parseInt(d[0]), Integer.parseInt(d[1]), Integer.parseInt(d[2]));
    }

    static Item pubMedItem(String id, JsonNode n) {
        boolean study = false;
        for (JsonNode t : n.path("pubtype")) study |= t.asString("").matches(".*(Trial|Study|Meta-Analysis).*");
        LocalDate date = slashDay(n.path("sortpubdate").asString(""));
        if (date == null || date.isAfter(LocalDate.now())) { // online now, printed in a later issue: the day it reached PubMed
            for (JsonNode h : n.path("history")) if ("entrez".equals(h.path("pubstatus").asString(""))) date = slashDay(h.path("date").asString(""));
        }
        String title = n.path("title").asString("").replaceAll("<[^>]+>", "").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&");
        return new Item(study ? "STUDY" : "RESEARCH", title, "https://pubmed.ncbi.nlm.nih.gov/" + id + "/", date,
                "PubMed – " + n.path("fulljournalname").asString("journal not named"));
    }

    private String get(String url) throws Exception {
        HttpResponse<String> answer = http.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(12))
                .header("User-Agent", "clinic-app/1.0").GET().build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (answer.statusCode() != 200) throw new java.io.IOException("HTTP " + answer.statusCode());
        return answer.body();
    }
}
