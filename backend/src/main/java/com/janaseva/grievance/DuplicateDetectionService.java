package com.janaseva.grievance;

import com.janaseva.audit.BusinessAuditService;
import com.janaseva.common.BusinessException;
import com.janaseva.queue.QueueService;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Module 9: Duplicate and spam candidate detection with human-only
 * linking/removal.
 */
@Service
public class DuplicateDetectionService {
    private final JdbcTemplate db;
    private final QueueService queues;
    private final GrievanceService grievances;
    private final BusinessAuditService audit;
    private final boolean vectorEnabled;

    public DuplicateDetectionService(JdbcTemplate db, QueueService queues,
            GrievanceService grievances, BusinessAuditService audit,
            @Value("${jana.search.vector-enabled:false}") boolean vectorEnabled) {
        this.db = db;
        this.queues = queues;
        this.grievances = grievances;
        this.audit = audit;
        this.vectorEnabled = vectorEnabled;
    }

    public static String normalizeText(String input) {
        if (input == null)
            return "";
        return input.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{M}\\p{N}\\s]", " ").replaceAll("\\s+", " ").strip();
    }

    @Transactional
    public List<UUID> detectCandidates(UUID grievanceId) {
        var rows = db.query("""
                select municipality_id, ward_id, category_id, owner_id, title, description
                from foundation.grievances where id = ? and soft_deleted = false
                """, (rs, n) -> new Object[] {
                rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                rs.getObject(3, UUID.class), rs.getObject(4, UUID.class),
                rs.getString(5), rs.getString(6)
        }, grievanceId);
        if (rows.isEmpty())
            return List.of();
        Object[] g = rows.getFirst();
        String combined = (g[4] + " " + g[5]).strip();
        String norm = normalizeText(combined);

        List<Object[]> peers = db.query("""
                select id, owner_id, title, description,
                       similarity(coalesce(title,'') || ' ' || coalesce(description,''), ?) as trgm_sim
                from foundation.grievances
                where municipality_id = ? and ward_id = ? and category_id = ? and id <> ?
                  and soft_deleted = false and created_at >= now() - interval '72 hours'
                """, (rs, n) -> new Object[] {
                rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                rs.getString(3), rs.getString(4), rs.getDouble(5)
        }, combined, g[0], g[1], g[2], grievanceId);

        List<UUID> flagged = new java.util.ArrayList<>();
        for (Object[] p : peers) {
            UUID peerId = (UUID) p[0];
            String peerNorm = normalizeText(p[2] + " " + p[3]);
            double trgmSim = (Double) p[4];
            if (norm.equals(peerNorm)) {
                db.update("""
                        insert into foundation.duplicate_flags(
                            grievance_id, candidate_grievance_id, flag_type, similarity_score, source)
                        values (?, ?, 'EXACT_DUPLICATE', 1.0, 'RULE')
                        """, grievanceId, peerId);
                flagged.add(peerId);
                continue;
            }
            if (trgmSim >= 0.45) {
                db.update("""
                        insert into foundation.duplicate_flags(
                            grievance_id, candidate_grievance_id, flag_type, similarity_score, source)
                        values (?, ?, 'SIMILAR_CANDIDATE', ?, 'RULE')
                        """, grievanceId, peerId, Math.min(1.0, Math.max(0.0, trgmSim)));
                flagged.add(peerId);
            }
        }
        if (vectorEnabled) {
            var semPeers = db.query("""
                    select p.id, (1 - (p.embedding <=> s.embedding)) as cos_sim
                    from foundation.grievances s
                    join foundation.grievances p
                      on p.municipality_id = s.municipality_id
                     and p.category_id = s.category_id
                     and p.id <> s.id
                    where s.id = ?
                      and s.soft_deleted = false
                      and p.soft_deleted = false
                      and s.embedding is not null
                      and p.embedding is not null
                      and p.created_at >= now() - interval '72 hours'
                      and (1 - (p.embedding <=> s.embedding)) >= 0.82
                    order by p.embedding <=> s.embedding asc
                    limit 20
                    """, (rs, n) -> new Object[] { rs.getObject(1, UUID.class), rs.getDouble(2) }, grievanceId);
            for (Object[] sp : semPeers) {
                UUID peerId = (UUID) sp[0];
                if (!flagged.contains(peerId)) {
                    double cosSim = Math.min(1.0, Math.max(0.0, (Double) sp[1]));
                    db.update("""
                            insert into foundation.duplicate_flags(
                                grievance_id, candidate_grievance_id, flag_type, similarity_score, source)
                            values (?, ?, 'SIMILAR_CANDIDATE', ?, 'AI')
                            """, grievanceId, peerId, cosSim);
                    flagged.add(peerId);
                }
            }
        }
        return flagged;
    }

    @Transactional
    public void linkDuplicate(UUID duplicateId, UUID canonicalId, UUID officerId, String reason) {
        if (reason == null || reason.isBlank()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "DUPLICATE_REASON_REQUIRED",
                    "Duplicate linking reason is mandatory");
        }
        if (duplicateId.equals(canonicalId)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "SELF_DUPLICATE", "Cannot link grievance to itself");
        }
        String prev = db.queryForObject("select status from foundation.grievances where id = ?", String.class,
                duplicateId);
        db.update(
                """
                        update foundation.grievances
                        set status = 'DUPLICATE', soft_deleted = true, delete_reason = ?, version = version + 1, updated_at = now()
                        where id = ?
                        """,
                "Duplicate of " + canonicalId + ": " + reason.strip(), duplicateId);
        queues.removeIfPresent(duplicateId, officerId, "Confirmed duplicate of " + canonicalId);
        grievances.recordHistory(duplicateId, officerId, "OFFICER", "MARKED_DUPLICATE",
                prev, "DUPLICATE", reason.strip());
        audit.record(officerId, "HUMAN", "DUPLICATE_LINKED", "GRIEVANCE", duplicateId, canonicalId.toString());
    }
}
