package com.janaseva.auth.identity;

import jakarta.persistence.EntityManager;
import java.util.*;
import java.util.concurrent.*;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.*;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.postgresql.PostgreSQLContainer;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = "spring.datasource.hikari.connection-init-sql=SET search_path TO foundation, public")
@ActiveProfiles("test")
@Testcontainers
class IdentityIT {
    @Container static PostgreSQLContainer db = new PostgreSQLContainer(org.testcontainers.utility.DockerImageName.parse("pgvector/pgvector:pg17").asCompatibleSubstituteFor("postgres"))
            .withPassword(UUID.randomUUID().toString());

    @DynamicPropertySource
    static void upgrade(DynamicPropertyRegistry r) throws java.sql.SQLException {
        try (var connection = db.createConnection(""); var statement = connection.createStatement()) {
            statement.execute("create role municipal_app nologin");
        }
        var base = Flyway.configure().dataSource(db.getJdbcUrl(), db.getUsername(), db.getPassword())
                .schemas("foundation").target("1").load();
        assertEquals(1, base.migrate().migrationsExecuted);
        assertEquals(-964167677, base.info().current().getChecksum());
        try (var connection = db.createConnection(""); var statement = connection.createStatement()) {
            statement.execute("grant usage on schema foundation to municipal_app");
        }
        r.add("spring.datasource.url", db::getJdbcUrl);
        r.add("spring.datasource.username", db::getUsername);
        r.add("spring.datasource.password", db::getPassword);
        r.add("spring.flyway.user", db::getUsername);
        r.add("spring.flyway.password", db::getPassword);
        r.add("spring.data.redis.host", () -> "127.0.0.1");
        r.add("spring.data.redis.port", () -> 1);
        r.add("spring.data.redis.password", () -> UUID.randomUUID().toString());
    }

    @Autowired JdbcTemplate sql;
    @Autowired TransactionTemplate tx;
    @Autowired Users users;
    @Autowired Grants grants;
    @Autowired EntityManager em;
    @Autowired IdentityWriter writer;

    UUID add(String clause, Object... args) {
        return sql.queryForObject("insert into " + clause + " returning id", UUID.class, args);
    }

    int count(String clause, Object... args) {
        return sql.queryForObject("select count(*) from " + clause, Integer.class, args);
    }

    void reject(String clause, Object... args) {
        assertThrows(DataIntegrityViolationException.class, () -> add(clause, args));
    }

    UUID role(String code) {
        return sql.queryForObject("select id from roles where code=?", UUID.class, code);
    }

    @Test void applicationPrivileges() {
        UUID owner = tx.execute(status -> {
            sql.execute("set local role municipal_app");
            UUID id = writer.pending(ContactKind.MOBILE,"90000 00002");
            em.flush();
            return id;
        });
        assertEquals(1,count("user_contacts where user_id=? and verified_at is null",owner));
        for (String forbidden : List.of(
                "insert into users(status) values ('ACTIVE')",
                "update users set status='ACTIVE',version=version+1",
                "update user_contacts set verified_at=now()",
                "insert into user_contacts(verified_at) values(now())",
                "select * from user_credentials",
                "select * from service_accounts",
                "delete from account_status_history",
                "delete from role_permissions")) {
            var failure = assertThrows(DataAccessException.class, () -> tx.executeWithoutResult(status -> {
                sql.execute("set local role municipal_app");
                sql.execute(forbidden);
            }));
            assertEquals("42501", ((java.sql.SQLException) failure.getMostSpecificCause()).getSQLState());
        }
    }

    @Test void upgradeAndMetadata(@Autowired Flyway flyway) {
        flyway.validate();
        assertEquals("18", flyway.info().current().getVersion().toString());
        assertEquals(0, flyway.migrate().migrationsExecuted);
        assertEquals(65, count("information_schema.tables where table_schema='foundation' and table_name <> 'flyway_schema_history'"));
        assertEquals(65, count("information_schema.columns where table_schema='foundation' and column_name='id' and data_type='uuid'"));
        assertEquals(0, count("information_schema.referential_constraints where constraint_schema='foundation' and delete_rule <> 'RESTRICT'"));
        assertEquals(1, count("pg_indexes where schemaname='foundation' and indexname='verified_identifier'"));
    }

    @Test void passwordlessAndClaims() {
        UUID a = writer.pending(ContactKind.EMAIL, " Alias+One@Example.org ");
        UUID b = writer.pending(ContactKind.EMAIL, "alias+one@example.org");
        assertNotEquals(a, b);
        assertEquals("Alias+One@Example.org", sql.queryForObject("select display_value from user_contacts where user_id=?", String.class, a));
        assertEquals(2, count("user_contacts where identifier='alias+one@example.org' and expires_at is not null"));
        assertEquals(0, count("user_credentials where user_id=?", a));
        assertEquals(AccountState.PENDING_ACTIVATION, users.findById(a).orElseThrow().status);
        String verify = "update user_contacts set verified_at=now(),expires_at=null,version=version+1 where user_id=?";
        assertEquals(1, sql.update(verify, b));
        assertThrows(DuplicateKeyException.class, () -> sql.update(verify, a));
        assertThrows(DataIntegrityViolationException.class, () -> sql.update(
                "update user_contacts set identifier='other@example.org',display_value='other@example.org',version=version+1 where user_id=?", b));
        String bad = "user_contacts(user_id,kind,identifier,display_value) values (?,'MOBILE','+919000000001','+919000000001')";
        reject(bad,a);
        reject("user_contacts(user_id,kind,identifier,display_value,verified_at) values (?,'EMAIL','bad','bad',clock_timestamp())",a);
        UUID stale = add("user_contacts(user_id,kind,identifier,display_value,created_at,expires_at) values (?,'MOBILE','+919000000001','+919000000001',now()-interval '2 hours',now()-interval '1 hour')",a);
        assertThrows(DataIntegrityViolationException.class, () -> sql.update(
                "update user_contacts set verified_at=now(),expires_at=null,version=1 where id=?",stale));
    }

    @Test void externalSubjectAndProfiles() {
        UUID a = add("users default values");
        UUID b = add("users default values");
        String link = "external_identities(user_id,provider,issuer,subject) values (?,'google','https://issuer.example','123')";
        add(link,a);
        reject(link,b);
        add("citizen_profiles(user_id) values (?)",a);
        add("admin_profiles(user_id,code) values (?,'ADM')",a);
        reject("citizen_profiles(user_id) values (?)",a);
        reject("citizen_profiles(user_id) values (?)",UUID.randomUUID());
        assertThrows(DataIntegrityViolationException.class, () -> sql.update("delete from users where id=?",a));
        String grant = "user_role_assignments(user_id,role_id,scope) values (?,?,?)";
        add(grant,a,role("SUPER_ADMIN"),"GLOBAL");
        reject(grant,b,role("SUPER_ADMIN"),"GLOBAL");
        reject(grant,b,role("CITIZEN"),"SELF");
        reject(grant,a,role("MUNICIPAL_ADMIN"),"MUNICIPAL");
    }

    @Test void hierarchy() {
        String municipality = "municipalities(code,name) values (?,'Test')";
        UUID m = add(municipality,"M1");
        UUID other = add(municipality,"M2");
        reject(municipality,"M1");
        String department = "departments(municipality_id,code,name) values (?,?,'Dept')";
        UUID d = add(department,m,"D1");
        UUID d2 = add(department,m,"D2");
        reject(department,UUID.randomUUID(),"MISSING");
        String section = "sub_departments(department_id,code,name) values (?,?,'Section')";
        UUID s = add(section,d,"S1");
        UUID s2 = add(section,d,"S2");
        UUID foreign = add(section,d2,"S3");
        reject(section,UUID.randomUUID(),"BAD");
        String ward = "wards(municipality_id,code,name) values (?,?,'Ward')";
        UUID w = add(ward,m,"W1");
        UUID w2 = add(ward,m,"W2");
        UUID wrong = add(ward,other,"W1");
        String profile = "officer_profiles(user_id,code) values (?,?)";
        UUID owner = add("users default values");
        UUID colleague = add("users default values");
        UUID o = add(profile,owner,"JS-WAT-001-LEAK-O001");
        UUID o2 = add(profile,colleague,"O2");
        reject(profile,add("users default values"),"O2");
        String bind = "officer_assignments(officer_id,municipality_id,department_id,section_id,ward_id,scope) values (?,?,?,?,?,?)";
        UUID assigned = add(bind,o,m,d,s,w,"SECTION");
        add(bind,o2,m,d,s,w,"SECTION");
        add(bind,o,m,d,s2,w2,"SECTION");
        UUID dept = add(bind,o,m,d,null,null,"DEPARTMENT");
        reject(bind,o,other,d,s,null,"SECTION");
        reject(bind,o,m,d,foreign,w,"SECTION");
        reject(bind,o,m,d,s,wrong,"SECTION");
        reject(bind,o,m,d,UUID.randomUUID(),null,"SECTION");
        reject(bind,o,m,d,null,w,"SECTION");
        String grant = "user_role_assignments(user_id,role_id,scope,officer_id,assignment_id) values (?,?,?,?,?)";
        add(grant,owner,role("SECTION_HEAD"),"SECTION",o,assigned);
        add(grant,owner,role("DEPARTMENT_HEAD"),"DEPARTMENT",o,dept);
        reject(grant,colleague,role("OFFICER"),"SECTION",o,assigned);
        reject(grant,colleague,role("OFFICER"),"SECTION",o2,assigned);
        reject(grant,owner,role("DEPARTMENT_HEAD"),"SECTION",o,assigned);
        assertThrows(DataIntegrityViolationException.class, () -> sql.update(
                "update officer_assignments set section_id=?,version=1 where id=?",s2,assigned));
        tx.executeWithoutResult(status -> {
            var match = grants.inSection(owner,m,s,w);
            assertEquals(1, match.size());
            assertEquals(RoleCode.SECTION_HEAD, match.getFirst().role.code);
            assertEquals("D1", match.getFirst().assignment.department.code);
            assertTrue(grants.inSection(owner,m,s,w2).isEmpty());
            assertTrue(grants.inSection(owner,other,s,w).isEmpty());
        });
        assertThrows(DataIntegrityViolationException.class, () -> tx.executeWithoutResult(status -> {
            UUID temp = add(municipality,"TEMP");
            add(bind,o,temp,d,s,w,"SECTION");
        }));
        assertEquals(0,count("municipalities where code='TEMP'"));
    }

    @Test void municipalAdministratorAndCallback() {
        UUID user = add("users default values");
        UUID municipality = add("municipalities(code,name) values ('LOCAL','Local')");
        String grant = "user_role_assignments(user_id,role_id,municipality_id,scope) values (?,?,?,'MUNICIPAL')";
        UUID admin = role("MUNICIPAL_ADMIN");
        reject(grant,user,admin,municipality);
        add("admin_profiles(user_id,code) values (?,'LOCAL-ADMIN')",user);
        add(grant,user,admin,municipality);
        reject(grant,user,admin,UUID.randomUUID());
        UUID callback = add("service_accounts(code,audience) values ('CALLBACK','JANA_CALLBACK')");
        String bind = "service_permissions(service_id,audience,permission) values (?,'JANA_CALLBACK',?)";
        add(bind,callback,"ai:result:return");
        reject(bind,callback,"ai:document:ocr");
        reject(bind,callback,"ai:result:return");
        assertThrows(DataIntegrityViolationException.class, () -> sql.update(
                "update service_accounts set status='ACTIVE',version=1 where id=?", callback));
    }

    @Test void permissions() {
        assertEquals(7,count("roles"));
        for (String code : List.of("GUEST","GURU_SERVICE","COLLECTOR","AI_OPERATOR","AI_REVIEWER"))
            reject("roles(code,scope) values (?,'GLOBAL')",code);
        reject("roles(code,scope) values ('OFFICER','SECTION')");
        reject("permissions(code) values ('identity:read_self')");
        UUID p = sql.queryForObject("select id from permissions where code='identity:read_self'", UUID.class);
        String map = "role_permissions(role_id,permission_id) values (?,?)";
        add(map,role("CITIZEN"),p);
        reject(map,role("CITIZEN"),p);
    }

    private void race(Runnable attempt) throws Exception {
        var barrier = new CyclicBarrier(2);
        Callable<Boolean> contender = () -> {
            barrier.await(10,TimeUnit.SECONDS);
            try {
                tx.executeWithoutResult(status -> attempt.run());
                return true;
            } catch (DuplicateKeyException conflict) {
                return false;
            }
        };
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(contender);
            var b = pool.submit(contender);
            assertNotEquals(a.get(15,TimeUnit.SECONDS), b.get(15,TimeUnit.SECONDS));
        }
    }

    @Test void concurrentGrants() throws Exception {
        UUID id = add("users default values");
        add("citizen_profiles(user_id) values (?)", id);
        UUID citizen = role("CITIZEN");
        race(() -> add("user_role_assignments(user_id,role_id,scope) values (?,?,'SELF')",id,citizen));
        assertEquals(1,count("user_role_assignments where user_id=?",id));
    }

    @Test void concurrentCreation() throws Exception {
        race(() -> {
            UUID id = add("users default values");
            add("user_contacts(user_id,kind,identifier,display_value,verified_at) values (?,'MOBILE','+919000000012','+919000000012',clock_timestamp())",id);
        });
        assertEquals(1,count("user_contacts where identifier='+919000000012'"));
    }

    @Test void lifecycleAndRollback() {
        int before = count("users");
        assertThrows(IllegalArgumentException.class, () -> writer.pending(ContactKind.MOBILE,"bad"));
        assertEquals(before,count("users"));
        for (AccountState state : AccountState.values()) add("users(status) values (?)",state.name());
        reject("users(status) values ('UNKNOWN')");
        UUID a = add("users default values");
        UUID actor = add("users default values");
        reject("user_credentials(user_id,password_hash) values (?,'invalid')",a);
        String phc = "$argon2id$v=19$m=65536,t=3,p=1$" + "A".repeat(22) + "$" + "B".repeat(43);
        add("user_credentials(user_id,password_hash) values (?,?)",a,phc);
        String hist = "account_status_history(user_id,actor_id,previous_status,new_status,reason_code) values (?,?,'PENDING_ACTIVATION','ACTIVE','CHECKED')";
        assertThrows(DataIntegrityViolationException.class, () -> tx.executeWithoutResult(status -> {
            sql.update("update users set status='ACTIVE',version=1 where id=?",a);
            add(hist,a,UUID.randomUUID());
        }));
        assertEquals(AccountState.PENDING_ACTIVATION,users.findById(a).orElseThrow().status);
        tx.executeWithoutResult(status -> {
            sql.update("update users set status='ACTIVE',version=1 where id=?",a);
            add(hist,a,actor);
        });
        assertEquals(1,count("account_status_history where user_id=? and actor_id=?",a,actor));
        assertThrows(DataIntegrityViolationException.class, () -> sql.update("delete from account_status_history where user_id=?",a));
        assertThrows(DataIntegrityViolationException.class, () -> sql.update("update users set id=gen_random_uuid(),version=2 where id=?",a));
    }

    @Test void invitations() {
        UUID a = add("users default values");
        UUID actor = add("users default values");
        String create = "account_invitations(user_id,invited_by,token_digest,expires_at) values (?,?,?,now()+interval '1 hour')";
        reject(create,a,actor,"invalid");
        UUID invitation = add(create,a,actor,"a".repeat(64));
        String consume = "update account_invitations set consumed_at=now(),version=version+1 where id=?";
        assertEquals(1,sql.update(consume,invitation));
        assertThrows(DataIntegrityViolationException.class, () -> sql.update(
                "update account_invitations set consumed_at=null,version=2 where id=?",invitation));
        UUID expired = add("account_invitations(user_id,invited_by,token_digest,created_at,expires_at) values (?,?,?,now()-interval '2 hours',now()-interval '1 hour')",a,actor,"b".repeat(64));
        assertThrows(DataIntegrityViolationException.class, () -> sql.update(consume,expired));
    }

    @Test void machines() {
        String service = "service_accounts(code,audience,secret_digest) values (?,'GURU_API',?)";
        UUID bot = add(service,"BOT","c".repeat(64));
        reject(service,"BOT",null);
        reject(service,"OTHER","invalid");
        String scope = "service_permissions(service_id,audience,permission) values (?,?,?)";
        add(scope,bot,"GURU_API","ai:document:ocr");
        reject(scope,bot,"GURU_API","ai:result:return");
        reject(scope,bot,"JANA_CALLBACK","ai:result:return");
        reject(scope,bot,"GURU_API","identity:read_self");
        reject("user_role_assignments(user_id,role_id,scope) values (?,?,'GLOBAL')",bot,role("SUPER_ADMIN"));
        assertEquals(1,sql.update("update service_accounts set status='ACTIVE',version=1 where id=?",bot));
        assertEquals(1,sql.update("update service_accounts set status='SUSPENDED',secret_digest=?,credential_version=1,version=2 where id=?","d".repeat(64),bot));
        sql.update("update service_accounts set status='REVOKED',version=3 where id=?",bot);
        assertThrows(DataIntegrityViolationException.class, () -> sql.update(
                "update service_accounts set status='ACTIVE',version=4 where id=?",bot));
        assertEquals(ServiceState.REVOKED,em.find(ServiceAccount.class,bot).status);
    }

    @Test void optimisticUpdates() {
        UUID id = add("users default values");
        User stale = users.findById(id).orElseThrow();
        User current = users.findById(id).orElseThrow();
        current.status = AccountState.SUSPENDED;
        users.save(current);
        stale.status = AccountState.ACTIVE;
        assertThrows(OptimisticLockingFailureException.class, () -> users.save(stale));
        assertEquals(AccountState.SUSPENDED,users.findById(id).orElseThrow().status);
    }
}
