package com.resortclinic.backend.chat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * The trusted texts the health chatbot may answer from (owner: Hagar): IFRC First Aid Guidelines 2025, MedlinePlus
 * health topics and – when added – the CDC Yellow Book 2026. Built offline by backend/tools/build_health_kb.py into
 * src/main/resources/health-kb/health-kb.json: every piece of text with its source, link and Gemini embedding.
 * Read once at start-up (about 450 pieces, 2.5 MB); nothing is written at run time.
 */
@Component
public class HealthKnowledgeBase {

    private static final Logger log = LoggerFactory.getLogger(HealthKnowledgeBase.class);

    public record Chunk(String id, String source, String title, String section, String url, Integer page, String text,
                        float[] vector) {
    }

    public record SourceInfo(String name, String publisher, String url, String licence) {
    }

    public record Hit(Chunk chunk, double score) {
    }

    private final List<Chunk> chunks;
    private final Map<String, SourceInfo> sources;
    private final String embeddingModel;
    private final int dimensions;

    @Autowired
    public HealthKnowledgeBase(ObjectMapper json,
                               @Value("${HEALTH_KB:classpath:health-kb/health-kb.json}") Resource file) {
        List<Chunk> list = new ArrayList<>();
        Map<String, SourceInfo> info = new LinkedHashMap<>();
        String model = null;
        int dims = 0;
        if (file.exists()) {
            try (InputStream in = file.getInputStream()) {
                JsonNode root = json.readTree(in);
                model = root.path("embeddingModel").isString() ? root.path("embeddingModel").asString() : null;
                dims = root.path("dimensions").asInt(0);
                for (Map.Entry<String, JsonNode> s : root.path("sources").properties()) {
                    JsonNode v = s.getValue();
                    info.put(s.getKey(), new SourceInfo(v.path("name").asString(), v.path("publisher").asString(),
                            v.path("url").asString(), v.path("licence").asString()));
                }
                for (JsonNode c : root.path("chunks")) {
                    float[] vector = decode(c.path("vector").asString(""), dims);
                    if (vector == null) continue;
                    list.add(new Chunk(c.path("id").asString(), c.path("source").asString(), c.path("title").asString(),
                            c.path("section").asString(""), c.path("url").asString(""),
                            c.path("page").isNumber() ? c.path("page").asInt() : null, c.path("text").asString(), vector));
                }
            } catch (IOException | RuntimeException e) {
                log.warn("The health knowledge base could not be read: {}", e.getMessage());
                list.clear();
            }
        } else {
            log.warn("No health knowledge base found at {} – the guest health chat is off.", file);
        }
        this.chunks = List.copyOf(list);
        this.sources = Map.copyOf(info);
        this.embeddingModel = model;
        this.dimensions = dims;
        if (!chunks.isEmpty()) log.info("Health knowledge base: {} pieces of text, embeddings by {}", chunks.size(), model);
    }

    /** For the tests. */
    public HealthKnowledgeBase(List<Chunk> chunks, Map<String, SourceInfo> sources, String embeddingModel, int dimensions) {
        this.chunks = List.copyOf(chunks);
        this.sources = Map.copyOf(sources);
        this.embeddingModel = embeddingModel;
        this.dimensions = dimensions;
    }

    static float[] decode(String base64, int dims) {
        if (base64.isEmpty() || dims <= 0) return null;
        ByteBuffer bytes = ByteBuffer.wrap(Base64.getDecoder().decode(base64)).order(ByteOrder.LITTLE_ENDIAN);
        if (bytes.remaining() != dims * 4) return null;
        float[] v = new float[dims];
        bytes.asFloatBuffer().get(v);
        return v;
    }

    public boolean isReady() {
        return !chunks.isEmpty() && embeddingModel != null && dimensions > 0;
    }

    public String embeddingModel() {
        return embeddingModel;
    }

    public int dimensions() {
        return dimensions;
    }

    public Map<String, SourceInfo> sources() {
        return sources;
    }

    public int size() {
        return chunks.size();
    }

    /** The k pieces closest to the question (all vectors have length 1: the dot product is the cosine similarity). */
    public List<Hit> search(float[] query, int k) {
        List<Hit> hits = new ArrayList<>(chunks.size());
        for (Chunk c : chunks) {
            double dot = 0;
            for (int i = 0; i < dimensions && i < query.length; i++) dot += c.vector()[i] * query[i];
            hits.add(new Hit(c, dot));
        }
        hits.sort(Comparator.comparingDouble(Hit::score).reversed());
        return hits.subList(0, Math.min(k, hits.size()));
    }
}
