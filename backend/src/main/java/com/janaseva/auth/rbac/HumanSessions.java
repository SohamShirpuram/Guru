package com.janaseva.auth.rbac;

import java.security.*;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import org.slf4j.MDC;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.*;
import org.springframework.transaction.support.TransactionTemplate;

@Service
class HumanSessions {
    enum Method { PASSWORD, OTP, OIDC }
    record Device(UUID id, String description, Instant created, Instant lastActivity, boolean current) {}
    record Login(Instant time, String description, String method) {}
    static final class Pair {
        final UUID session;
        final String access;
        final String refresh;
        final boolean remember;
        Pair(UUID id, String jwt, String secret, boolean persistent) {
            session=id; access=jwt; refresh=secret; remember=persistent;
        }
    }
    private record State(UUID id, UUID owner, UUID family, boolean remember, String assurance,
                         long version, Instant activity, boolean eligible) {}

    private final JdbcTemplate db;
    private final TransactionTemplate tx;
    private final HumanKeys keys;
    private final Clock clock;
    private final RefreshLimit limit;
    private final SecureRandom random = new SecureRandom();

    HumanSessions(JdbcTemplate db, PlatformTransactionManager manager, HumanKeys keys, Clock clock, RefreshLimit limit) {
        this.db=db;
        this.tx=new TransactionTemplate(manager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        tx.setTimeout(12);
        this.keys=keys;
        this.clock=clock;
        this.limit=limit;
    }

    @EventListener(ApplicationReadyEvent.class)
    void register() {
        if (keys.active==null) return;
        tx.executeWithoutResult(status -> {
            if (db.update("""
                insert into foundation.signing_key_metadata(kid,fingerprint,registered_at)
                values (?,?,?) on conflict(kid) do nothing
                """,keys.active,Base64.getUrlDecoder().decode(keys.active),now())==1)
                event(null,null,"KEY_ACTIVATED");
            if (!trusted(keys.active)) throw new IllegalStateException("Retired signing key");
        });
    }

    private boolean trusted(String kid) {
        return Boolean.TRUE.equals(db.queryForObject("""
            select exists(select from foundation.signing_key_metadata where kid=? and retired_at is null)
            """,Boolean.class,kid));
    }

    private Timestamp now() { return Timestamp.from(clock.instant()); }

    private void event(UUID owner,UUID session,String reason) {
        UUID correlation;
        try { correlation=UUID.fromString(Objects.toString(MDC.get("correlation"),"")); }
        catch (IllegalArgumentException invalid) { correlation=UUID.randomUUID(); }
        db.update("""
            insert into foundation.security_events(user_id,session_id,occurred_at,correlation_id,reason)
            values (?,?,?,?,?)
            """,owner,session,now(),correlation,reason);
    }

    // Serialize every device mutation for one account, including logout-all and initial issuance.
    private void lock(UUID owner) {
        db.queryForObject("select pg_advisory_xact_lock(?)",Object.class,
                owner.getMostSignificantBits() ^ owner.getLeastSignificantBits());
    }

    private static AccessDeniedException deny() { return new AccessDeniedException("Denied"); }

    // Package-internal future authentication-provider boundary. Never accept a bearer session here.
    Pair open(Authentication result, Method method, boolean remember, String description) {
        if (result==null || !result.isAuthenticated() || !(result.getPrincipal() instanceof Actor a)
                || a.kind()!=Actor.Kind.HUMAN || a.session()!=null || !"ACTIVE".equals(a.status())
                || method==null) throw deny();
        return tx.execute(status -> {
            lock(a.id());
            if (!Boolean.TRUE.equals(db.queryForObject("""
                select exists(select from foundation.users where id=? and status='ACTIVE' and credential_version=?)
                """,Boolean.class,a.id(),a.credentialVersion()))) throw deny();
            Timestamp time=now();
            String label = "Mobile".equals(description) ? "Mobile" : "Browser".equals(description) ? "Browser" : "Other";
            UUID device = db.queryForObject("""
                insert into foundation.trusted_devices(user_id,description,created_at) values (?,?,?) returning id
                """,UUID.class,a.id(),label,time);
            UUID id = db.queryForObject("""
                insert into foundation.user_sessions(user_id,device_id,created_at,authenticated_at,last_activity,
                    remember_me,method,assurance,credential_version) values (?,?,?,?,?,?,?,?,?) returning id
                """,UUID.class,a.id(),device,time,time,time,remember,method.name(),a.assurance().name(),a.credentialVersion());
            UUID family=db.queryForObject("insert into foundation.token_families(session_id) values (?) returning id",UUID.class,id);
            db.update("insert into foundation.login_history(user_id,session_id,occurred_at) values (?,?,?)",a.id(),id,time);
            event(a.id(),id,"CREATED");
            event(a.id(),id,"NEW_DEVICE");
            return issue(a.id(),id,family,remember);
        });
    }

    private Pair issue(UUID owner,UUID id,UUID family,boolean remember) {
        if (keys.active==null || !trusted(keys.active)) throw deny();
        byte[] bytes=new byte[32];
        random.nextBytes(bytes);
        String refresh=Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        db.update("insert into foundation.refresh_tokens(family_id,digest,issued_at) values (?,?,?)",family,digest(refresh),now());
        return new Pair(id,keys.sign(owner,id,clock.instant()),refresh,remember);
    }

    static byte[] digest(String token) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(token.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        } catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }

    private State live(UUID owner,UUID id) {
        var rows = db.query("""
            select s.remember_me,s.assurance,s.credential_version,s.last_activity,f.id,
                u.status='ACTIVE' and u.credential_version=s.credential_version and f.revoked_at is null
            from foundation.user_sessions s join foundation.users u on u.id=s.user_id
            join foundation.token_families f on f.session_id=s.id
            where s.user_id=? and s.id=? and s.status='ACTIVE'
            """,(r,n)->new State(id,owner,r.getObject(5,UUID.class),r.getBoolean(1),r.getString(2),r.getLong(3),
                r.getTimestamp(4).toInstant(),r.getBoolean(6)),owner,id);
        if (rows.isEmpty()) return null;
        State s=rows.getFirst();
        if (!s.eligible || !clock.instant().isBefore(s.activity.plusSeconds(900))) {
            revoke(owner,id,s.eligible?"IDLE":"INELIGIBLE");
            return null;
        }
        return s;
    }

    private void revoke(UUID owner,UUID id,String reason) {
        Timestamp time=now();
        if (db.update("""
            update foundation.user_sessions set status=?,reason=?,revoked_at=?
            where user_id=? and id=? and status='ACTIVE'
            ""","IDLE".equals(reason)?"EXPIRED":"REVOKED",reason,time,owner,id)==0) return;
        db.update("update foundation.token_families set revoked_at=? where session_id=?",time,id);
        db.update("""
            update foundation.refresh_tokens set revoked_at=? where family_id=
            (select id from foundation.token_families where session_id=?) and revoked_at is null and consumed_at is null
            """,time,id);
        event(owner,id,reason);
        event(owner,id,"REVOKED");
    }

    // Return null for expected denials so reuse and expiry writes commit before the caller responds.
    Pair rotate(UUID expectedSession,String token) {
        if (expectedSession==null || token==null || !token.matches("[A-Za-z0-9_-]{43}")) return null;
        byte[] hash=digest(token);
        return tx.execute(status -> {
            var owners=db.queryForList("""
                select s.user_id from foundation.refresh_tokens t join foundation.token_families f on f.id=t.family_id
                join foundation.user_sessions s on s.id=f.session_id where t.digest=? and s.id=?
                """,UUID.class,hash,expectedSession);
            if (owners.isEmpty()) { event(null,null,"SUSPICIOUS"); return null; }
            UUID owner=owners.getFirst();
            lock(owner);
            State s=live(owner,expectedSession);
            if (s==null) return null;
            if (Boolean.TRUE.equals(db.queryForObject("""
                select consumed_at is not null from foundation.refresh_tokens where family_id=? and digest=?
                """,Boolean.class,s.family,hash))) {
                revoke(owner,s.id,"REUSE");
                return null;
            }
            if (!limit.allow(s.id)) { event(owner,s.id,"SUSPICIOUS"); return null; }
            if (!clock.instant().isBefore(s.activity.plusSeconds(900))) {
                revoke(owner,s.id,"IDLE");
                return null;
            }
            if (db.update("""
                update foundation.refresh_tokens set consumed_at=? where digest=? and family_id=?
                and consumed_at is null and revoked_at is null
                """,now(),hash,s.family)!=1) return null;
            db.update("update foundation.user_sessions set last_refresh=greatest(last_refresh,?) where id=?",now(),s.id);
            event(owner,s.id,"REFRESH");
            return issue(owner,s.id,s.family,s.remember);
        });
    }

    Actor authenticate(String token) {
        var claims=keys.verify(token,clock.instant());
        return tx.execute(status -> {
            if (claims==null || !trusted(claims.kid())) { event(null,null,"INVALID_JWT"); return null; }
            lock(claims.user());
            State s=live(claims.user(),claims.session());
            if (s==null || !s.assurance.matches("BASIC|MFA") || keys.verify(token,clock.instant())==null) {
                event(null,null,"INVALID_JWT");
                return null;
            }
            return new Actor(s.owner,Actor.Kind.HUMAN,"ACTIVE",s.version,Actor.Assurance.valueOf(s.assurance),
                    s.id,null,null,Set.of(),Set.of());
        });
    }

    private <T> T owned(java.util.function.Function<State,T> work) {
        Authentication auth=SecurityContextHolder.getContext().getAuthentication();
        if (auth==null || !auth.isAuthenticated() || !(auth.getPrincipal() instanceof Actor a)
                || a.kind()!=Actor.Kind.HUMAN || a.session()==null) throw deny();
        T value=tx.execute(status -> {
            lock(a.id());
            State s=live(a.id(),a.session());
            if (s==null || s.version!=a.credentialVersion()) return null;
            return work.apply(s);
        });
        if (value==null) throw deny();
        return value;
    }

    UUID current() { return owned(State::id); }

    List<Device> devices() {
        return owned(s -> db.query("""
            select s.id,d.description,s.created_at,s.last_activity from foundation.user_sessions s
            join foundation.trusted_devices d on d.id=s.device_id
            join foundation.token_families f on f.session_id=s.id and f.revoked_at is null
            where s.user_id=? and s.status='ACTIVE' and s.credential_version=? and s.last_activity>?
            order by s.created_at desc,s.id
            """,(r,n)->new Device(r.getObject(1,UUID.class),r.getString(2),r.getTimestamp(3).toInstant(),
                r.getTimestamp(4).toInstant(),s.id.equals(r.getObject(1,UUID.class))),s.owner,s.version,
                Timestamp.from(clock.instant().minusSeconds(900))));
    }

    List<Login> history() {
        return owned(s -> db.query("""
            select h.occurred_at,d.description,s.method from foundation.login_history h
            join foundation.user_sessions s on s.id=h.session_id join foundation.trusted_devices d on d.id=s.device_id
            where h.user_id=? order by h.occurred_at desc limit 50
            """,(r,n)->new Login(r.getTimestamp(1).toInstant(),r.getString(2),r.getString(3)),s.owner));
    }

    boolean remove(UUID target) {
        return owned(s -> {
            if (live(s.owner,target)==null) return false;
            revoke(s.owner,target,"DEVICE");
            if (!target.equals(s.id)) touch(s);
            return true;
        });
    }

    private void touch(State s) {
        db.update("update foundation.user_sessions set last_activity=greatest(last_activity,?) where id=?",now(),s.id);
    }

    public void touchCurrent() {
        owned(s -> {
            touch(s);
            return true;
        });
    }

    void logout(boolean all) {
        owned(s -> {
            var ids = all ? db.queryForList("""
                select id from foundation.user_sessions where user_id=? and status='ACTIVE'
                """,UUID.class,s.owner) : List.of(s.id);
            for (UUID id : ids) revoke(s.owner,id,all?"LOGOUT_ALL":"LOGOUT");
            return true;
        });
    }
}
