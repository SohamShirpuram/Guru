package com.janaseva.search;

import com.janaseva.common.IdempotencyService;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Authorization-scoped PostgreSQL search (Exact + tsvector FTS + pg_trgm + optional pgvector cosine RRF).
 */
@Service
public class HybridSearchService {
    public static final int EMBEDDING_DIM = 384;

    public record SearchFilter(String query, UUID municipalityId, UUID wardId, UUID categoryId,
                               String severity, String status, Instant fromDate, Instant toDate,
                               int page, int size) {}

    public record SearchHit(UUID id, String publicRef, UUID municipalityId, UUID wardId, UUID categoryId,
                            String title, String severity, String status, double rrfScore, String matchSource) {}

    private static final int RRF_K = 60;
    private final JdbcTemplate db;
    private final StringRedisTemplate redis;
    private final boolean vectorEnabled;

    public HybridSearchService(
            JdbcTemplate db,
            StringRedisTemplate redis,
            @Value("${jana.search.vector-enabled:false}") boolean vectorEnabled) {
        this.db = db;
        this.redis = redis;
        this.vectorEnabled = vectorEnabled;
    }

    public boolean isVectorEnabled() {
        return vectorEnabled;
    }

    public void upsertGrievanceEmbedding(UUID grievanceId, float[] vector, String modelVersion) {
        if (grievanceId == null) {
            throw new IllegalArgumentException("grievanceId is required");
        }
        if (modelVersion == null || modelVersion.isBlank() || modelVersion.length() > 80) {
            throw new IllegalArgumentException("Valid modelVersion (1..80 chars) is required");
        }
        String literal = toNormalizedVectorLiteral(vector);
        db.update(
                "update foundation.grievances "
                        + "set embedding = cast(? as vector), embedding_model_version = ?, embedded_at = now() "
                        + "where id = ? and soft_deleted = false",
                literal, modelVersion.strip(), grievanceId);
    }

    public List<SearchHit> searchGrievances(UUID actorId, boolean privilegedScope, SearchFilter filter) {
        return searchGrievances(actorId, privilegedScope, filter, null);
    }

    public List<SearchHit> searchGrievances(UUID actorId, boolean privilegedScope, SearchFilter filter, float[] queryVector) {
        int page = Math.max(0, filter.page());
        int size = Math.min(50, Math.max(1, filter.size() <= 0 ? 20 : filter.size()));
        String q = filter.query() == null ? "" : filter.query().strip();
        String vectorLiteral = (vectorEnabled && queryVector != null) ? toNormalizedVectorLiteral(queryVector) : null;

        String cacheKey = "search:grievances:" + IdempotencyService.sha256(
                actorId + "|" + privilegedScope + "|" + q + "|" + (vectorLiteral != null ? IdempotencyService.sha256(vectorLiteral) : "none")
                        + "|" + filter.municipalityId() + "|" + filter.wardId() + "|" + filter.categoryId() + "|"
                        + filter.severity() + "|" + filter.status() + "|" + page + "|" + size);
        try {
            String cached = redis.opsForValue().get(cacheKey);
            if (cached != null && !cached.isBlank()) {
                return deserializeHits(cached);
            }
        } catch (RuntimeException ignored) {
        }

        List<Object> params = new ArrayList<>();
        StringBuilder where = new StringBuilder(" where g.soft_deleted = false ");
        if (!privilegedScope) {
            where.append(" and g.owner_id = ? ");
            params.add(actorId);
        }
        if (filter.municipalityId() != null) {
            where.append(" and g.municipality_id = ? ");
            params.add(filter.municipalityId());
        }
        if (filter.wardId() != null) {
            where.append(" and g.ward_id = ? ");
            params.add(filter.wardId());
        }
        if (filter.categoryId() != null) {
            where.append(" and g.category_id = ? ");
            params.add(filter.categoryId());
        }
        if (filter.severity() != null && !filter.severity().isBlank()) {
            where.append(" and g.severity = ? ");
            params.add(filter.severity().strip());
        }
        if (filter.status() != null && !filter.status().isBlank()) {
            where.append(" and g.status = ? ");
            params.add(filter.status().strip());
        }
        if (filter.fromDate() != null) {
            where.append(" and g.created_at >= ? ");
            params.add(Timestamp.from(filter.fromDate()));
        }
        if (filter.toDate() != null) {
            where.append(" and g.created_at <= ? ");
            params.add(Timestamp.from(filter.toDate()));
        }

        Map<UUID, SearchHit> fused = new LinkedHashMap<>();
        Map<UUID, Double> scores = new LinkedHashMap<>();

        if (!q.isBlank()) {
            List<Object> exactParams = new ArrayList<>(params);
            exactParams.add(q);
            exactParams.add(q);
            var exactRows = db.query(
                    "select g.id, g.public_ref, g.municipality_id, g.ward_id, g.category_id, g.title, g.severity, g.status "
                            + "from foundation.grievances g " + where + " and (g.public_ref = ? or cast(g.id as text) = ?) limit 5",
                    (rs, n) -> new SearchHit(
                            rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class),
                            rs.getObject(4, UUID.class), rs.getObject(5, UUID.class), rs.getString(6),
                            rs.getString(7), rs.getString(8), 100.0, "EXACT"),
                    exactParams.toArray());
            for (SearchHit h : exactRows) {
                fused.put(h.id(), h);
                scores.put(h.id(), 100.0);
            }

            List<Object> ftsParams = new ArrayList<>(params);
            ftsParams.add(q);
            ftsParams.add(q);
            var ftsRows = db.query(
                    "select g.id, g.public_ref, g.municipality_id, g.ward_id, g.category_id, g.title, g.severity, g.status "
                            + "from foundation.grievances g " + where
                            + " and g.search_tsv @@ plainto_tsquery('simple', ?) "
                            + "order by ts_rank_cd(g.search_tsv, plainto_tsquery('simple', ?)) desc limit 50",
                    (rs, n) -> new SearchHit(
                            rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class),
                            rs.getObject(4, UUID.class), rs.getObject(5, UUID.class), rs.getString(6),
                            rs.getString(7), rs.getString(8), 0.0, "FTS"),
                    ftsParams.toArray());
            addRrf(ftsRows, fused, scores, "FTS");

            List<Object> trgmParams = new ArrayList<>(params);
            trgmParams.add(q);
            trgmParams.add(q);
            var trgmRows = db.query(
                    "select g.id, g.public_ref, g.municipality_id, g.ward_id, g.category_id, g.title, g.severity, g.status "
                            + "from foundation.grievances g " + where
                            + " and similarity(coalesce(g.title,'') || ' ' || coalesce(g.description,''), ?) > 0.12 "
                            + "order by similarity(coalesce(g.title,'') || ' ' || coalesce(g.description,''), ?) desc limit 50",
                    (rs, n) -> new SearchHit(
                            rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class),
                            rs.getObject(4, UUID.class), rs.getObject(5, UUID.class), rs.getString(6),
                            rs.getString(7), rs.getString(8), 0.0, "FUZZY"),
                    trgmParams.toArray());
            addRrf(trgmRows, fused, scores, "FUZZY");

            if (vectorLiteral != null) {
                List<Object> vecParams = new ArrayList<>(params);
                vecParams.add(vectorLiteral);
                vecParams.add(vectorLiteral);
                var vecRows = db.query(
                        "select g.id, g.public_ref, g.municipality_id, g.ward_id, g.category_id, g.title, g.severity, g.status "
                                + "from foundation.grievances g " + where
                                + " and g.embedding is not null and (1 - (g.embedding <=> cast(? as vector))) >= 0.35 "
                                + "order by g.embedding <=> cast(? as vector) asc limit 50",
                        (rs, n) -> new SearchHit(
                                rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class),
                                rs.getObject(4, UUID.class), rs.getObject(5, UUID.class), rs.getString(6),
                                rs.getString(7), rs.getString(8), 0.0, "VECTOR"),
                        vecParams.toArray());
                addRrf(vecRows, fused, scores, "VECTOR");
            }
        } else if (vectorLiteral != null) {
            List<Object> vecParams = new ArrayList<>(params);
            vecParams.add(vectorLiteral);
            vecParams.add(vectorLiteral);
            var vecRows = db.query(
                    "select g.id, g.public_ref, g.municipality_id, g.ward_id, g.category_id, g.title, g.severity, g.status "
                            + "from foundation.grievances g " + where
                            + " and g.embedding is not null and (1 - (g.embedding <=> cast(? as vector))) >= 0.35 "
                            + "order by g.embedding <=> cast(? as vector) asc limit 50",
                    (rs, n) -> new SearchHit(
                            rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class),
                            rs.getObject(4, UUID.class), rs.getObject(5, UUID.class), rs.getString(6),
                            rs.getString(7), rs.getString(8), 0.0, "VECTOR"),
                    vecParams.toArray());
            addRrf(vecRows, fused, scores, "VECTOR");
        } else {
            List<Object> listParams = new ArrayList<>(params);
            listParams.add(size);
            listParams.add(page * size);
            var rows = db.query(
                    "select g.id, g.public_ref, g.municipality_id, g.ward_id, g.category_id, g.title, g.severity, g.status "
                            + "from foundation.grievances g " + where + " order by g.created_at desc limit ? offset ?",
                    (rs, n) -> new SearchHit(
                            rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class),
                            rs.getObject(4, UUID.class), rs.getObject(5, UUID.class), rs.getString(6),
                            rs.getString(7), rs.getString(8), 1.0, "FILTER"),
                    listParams.toArray());
            for (SearchHit h : rows) {
                fused.put(h.id(), h);
                scores.put(h.id(), 1.0);
            }
        }

        List<SearchHit> ranked = scores.entrySet().stream()
                .sorted(Map.Entry.<UUID, Double>comparingByValue().reversed())
                .skip((long) page * size)
                .limit(size)
                .map(e -> {
                    SearchHit h = fused.get(e.getKey());
                    return new SearchHit(h.id(), h.publicRef(), h.municipalityId(), h.wardId(),
                            h.categoryId(), h.title(), h.severity(), h.status(), e.getValue(), h.matchSource());
                })
                .toList();

        try {
            if (!ranked.isEmpty()) {
                redis.opsForValue().set(cacheKey, serializeHits(ranked), Duration.ofSeconds(60));
            }
        } catch (RuntimeException ignored) {
        }
        return ranked;
    }

    private static void addRrf(List<SearchHit> rows, Map<UUID, SearchHit> fused, Map<UUID, Double> scores, String src) {
        for (int i = 0; i < rows.size(); i++) {
            SearchHit h = rows.get(i);
            double rrf = 1.0 / (RRF_K + i + 1);
            fused.putIfAbsent(h.id(), new SearchHit(h.id(), h.publicRef(), h.municipalityId(), h.wardId(),
                    h.categoryId(), h.title(), h.severity(), h.status(), 0.0, src));
            scores.merge(h.id(), rrf, Double::sum);
        }
    }

    private static String serializeHits(List<SearchHit> hits) {
        var sb = new StringBuilder();
        for (SearchHit h : hits) {
            sb.append(h.id()).append('|').append(h.publicRef()).append('|').append(h.municipalityId())
                    .append('|').append(h.wardId()).append('|').append(h.categoryId()).append('|')
                    .append(h.title().replace("|", " ").replace("\n", " ")).append('|')
                    .append(h.severity()).append('|').append(h.status()).append('|')
                    .append(h.rrfScore()).append('|').append(h.matchSource()).append('\n');
        }
        return sb.toString();
    }

    public static String toNormalizedVectorLiteral(float[] vector) {
        if (vector == null || vector.length != EMBEDDING_DIM) {
            throw new IllegalArgumentException("Embedding vector must have dimension " + EMBEDDING_DIM);
        }
        double sumSq = 0.0;
        for (float v : vector) {
            if (!Float.isFinite(v)) {
                throw new IllegalArgumentException("Embedding vector contains non-finite value");
            }
            sumSq += (double) v * v;
        }
        double norm = Math.sqrt(sumSq);
        if (norm <= 1e-9) {
            throw new IllegalArgumentException("Embedding vector norm must be non-zero");
        }
        var sb = new StringBuilder(EMBEDDING_DIM * 10);
        sb.append('[');
        for (int i = 0; i < vector.length; i++) {
            if (i > 0) sb.append(',');
            sb.append((float) (vector[i] / norm));
        }
        sb.append(']');
        return sb.toString();
    }

    private static List<SearchHit> deserializeHits(String raw) {
        List<SearchHit> out = new ArrayList<>();
        for (String line : raw.split("\n")) {
            if (line.isBlank()) continue;
            String[] p = line.split("\\|", -1);
            if (p.length == 10) {
                out.add(new SearchHit(UUID.fromString(p[0]), p[1], UUID.fromString(p[2]), UUID.fromString(p[3]),
                        UUID.fromString(p[4]), p[5], p[6], p[7], Double.parseDouble(p[8]), p[9]));
            }
        }
        return out;
    }
}
