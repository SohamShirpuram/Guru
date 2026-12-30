package com.janaseva.analytics;

import com.janaseva.common.BusinessException;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Module 18: Scoped municipal analytics from real persisted PostgreSQL records.
 */
@Service
public class AnalyticsService {
    public record MunicipalitySummary(
            UUID municipalityId, long totalGrievances, long pendingGrievances, long resolvedGrievances,
            long slaBreaches, long activeQueueEntries, long totalApplications, long aiAssessments) {}

    private final JdbcTemplate db;

    public AnalyticsService(JdbcTemplate db) {
        this.db = db;
    }

    public MunicipalitySummary summary(UUID actorUserId, UUID municipalityId) {
        Integer authorized = db.queryForObject("""
            select count(*) from foundation.user_role_assignments g
            join foundation.roles r on r.id = g.role_id
            where g.user_id = ? and (r.code = 'SUPER_ADMIN' or g.municipality_id = ?)
            """, Integer.class, actorUserId, municipalityId);
        if (authorized == null || authorized == 0) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "ANALYTICS_FORBIDDEN",
                    "Actor not authorized for municipality analytics");
        }

        long total = count("select count(*) from foundation.grievances where municipality_id = ? and soft_deleted = false", municipalityId);
        long pending = count("select count(*) from foundation.grievances where municipality_id = ? and soft_deleted = false and status not in ('RESOLVED','REJECTED','DUPLICATE','CANCELLED')", municipalityId);
        long resolved = count("select count(*) from foundation.grievances where municipality_id = ? and status = 'RESOLVED'", municipalityId);
        long breaches = count("""
            select count(*) from foundation.sla_records s join foundation.grievances g on g.id = s.grievance_id
            where g.municipality_id = ? and s.breached = true
            """, municipalityId);
        long queued = count("select count(*) from foundation.complaint_queues where municipality_id = ? and queue_state in ('WAITING','ACTIVE_PROCESSING')", municipalityId);
        long apps = count("select count(*) from foundation.municipal_applications where municipality_id = ?", municipalityId);
        long ai = count("""
            select count(*) from foundation.ai_assessments a join foundation.grievances g on g.id = a.resource_id
            where g.municipality_id = ?
            """, municipalityId);

        return new MunicipalitySummary(municipalityId, total, pending, resolved, breaches, queued, apps, ai);
    }

    private long count(String sql, UUID param) {
        Long val = db.queryForObject(sql, Long.class, param);
        return val == null ? 0L : val;
    }
}
