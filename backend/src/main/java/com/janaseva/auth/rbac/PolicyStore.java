package com.janaseva.auth.rbac;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.*;
import org.springframework.stereotype.Repository;

// One PostgreSQL snapshot for eligibility, grants, resource scope, count and page.
// No user-supplied SQL fragments, unscoped fallback or union of grant attributes.
@Repository
class PolicyStore {
    private final NamedParameterJdbcTemplate db;
    private final java.time.Clock clock;
    PolicyStore(NamedParameterJdbcTemplate db, java.time.Clock clock) { this.db=db; this.clock=clock; }

    record Match(boolean eligible, boolean allowed, Decision.Jurisdiction area, long count, List<UUID> ids) {}

    private static final String HUMAN = """
        with actor as (
          select id from foundation.users
          where id=:actor and status='ACTIVE' and credential_version=:version
          and (cast(:session as uuid) is null or exists (
            select from foundation.user_sessions s join foundation.token_families f on f.session_id=s.id
            where s.id=:session and s.user_id=:actor and s.status='ACTIVE' and f.revoked_at is null
            and s.credential_version=:version and s.assurance=:assurance and s.last_activity>:cutoff))
        ), bindings as (
          select r.code, g.assignment_id, g.municipality_id as city, a.municipality_id as municipality,
                 a.department_id as department, a.section_id as section, a.ward_id as ward
          from actor u join foundation.user_role_assignments g on g.user_id=u.id
          join foundation.roles r on r.id=g.role_id and r.scope=g.scope
          join foundation.role_permissions rp on rp.role_id=r.id
          join foundation.permissions p on p.id=rp.permission_id and p.code=:action
          left join foundation.officer_assignments a on a.id=g.assignment_id
          where (r.code='CITIZEN' and :action='identity:read_self')
             or (:mfa and (
                 (r.code='OFFICER' and :action='identity:work_assigned')
              or (r.code in ('SECTION_HEAD','DEPARTMENT_HEAD','MUNICIPAL_ADMIN')
                    and :action in ('identity:read_scope','identity:manage_officer'))
              or (r.code='SECURITY_ADMIN' and :action='identity:review_security')
              or (r.code='SUPER_ADMIN' and :action='identity:review_global')))
        ), visible as (
          select t.id, t.municipality_id, t.department_id, t.section_id, t.ward_id
          from foundation.officer_assignments t
          join foundation.officer_profiles o on o.id=t.officer_id
          where (cast(:target as uuid) is null or t.id=:target)
            and starts_with(o.code,:prefix)
            and (:action <> 'identity:manage_officer' or o.user_id <> :actor)
            and exists (
              select 1 from bindings b where
                (b.code='OFFICER' and o.user_id=:actor and t.id=b.assignment_id)
                or (b.code in ('MUNICIPAL_ADMIN','SECURITY_ADMIN') and b.city=t.municipality_id)
                or (b.code in ('DEPARTMENT_HEAD','SECTION_HEAD') and b.municipality=t.municipality_id
                    and b.department=t.department_id
                    and (b.code='DEPARTMENT_HEAD' or b.section=t.section_id)
                    and (b.ward is null or b.ward=t.ward_id)))
        )
        select exists(select from actor) eligible,
          case when :action='identity:read_self' then :target=:actor and exists(select from bindings)
               when :action='identity:review_global' then :global and exists(select from bindings)
               when :listing then exists(select from bindings)
               else exists(select from visible) end allowed,
          (select count(*) from visible) total, page.*
        from (values(1)) anchor(n)
        left join lateral (select * from visible order by id limit :size offset :offset) page on true
        order by page.id
        """;

    Match human(Actor actor, Action action, UUID target, String prefix, int size, int offset, boolean listing) {
        var params = parameters(actor).addValue("session",actor.session())
                .addValue("assurance",actor.assurance().name())
                .addValue("cutoff",java.sql.Timestamp.from(clock.instant().minusSeconds(900)))
                .addValue("action",action.code).addValue("target",target)
                .addValue("mfa", actor.assurance()==Actor.Assurance.MFA)
                .addValue("global",action==Action.REVIEW_GLOBAL && target==null)
                .addValue("listing",listing).addValue("prefix",prefix)
                .addValue("size",size).addValue("offset",offset);
        return db.query(HUMAN, params, rs -> {
            if (!rs.next()) throw new IllegalStateException("Missing result");
            var area = rs.getObject("id")==null || listing ? null : new Decision.Jurisdiction(
                    rs.getObject("municipality_id", UUID.class), rs.getObject("department_id", UUID.class),
                    rs.getObject("section_id", UUID.class), rs.getObject("ward_id", UUID.class));
            boolean eligible = rs.getBoolean("eligible");
            boolean allowed = rs.getBoolean("allowed");
            long total = rs.getLong("total");
            var ids = new java.util.ArrayList<UUID>();
            do {
                UUID id = rs.getObject("id", UUID.class);
                if (id != null) ids.add(id);
            } while (rs.next());
            return new Match(eligible,allowed,area,total,List.copyOf(ids));
        });
    }

    boolean machine(Actor actor, String scope) {
        return Boolean.TRUE.equals(db.queryForObject("""
            select exists(select from foundation.service_accounts s
                join foundation.service_permissions p on p.service_id=s.id and p.audience=s.audience
                where s.id=:actor and s.status='ACTIVE' and s.credential_version=:version
                and s.audience=:audience and p.permission=:permission)
            """, parameters(actor).addValue("audience",actor.audience().name())
                .addValue("permission",scope), Boolean.class));
    }

    private MapSqlParameterSource parameters(Actor actor) {
        return new MapSqlParameterSource("actor",actor.id()).addValue("version",actor.credentialVersion());
    }
}
