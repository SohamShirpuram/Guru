package com.janaseva.auth.rbac;

import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.IntFunction;
import java.util.stream.IntStream;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.*;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.*;
import org.springframework.dao.*;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.postgresql.PostgreSQLContainer;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties="spring.datasource.hikari.connection-timeout=2000")
@AutoConfigureMockMvc(printOnlyOnFailure=false, print=org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint.NONE)
@org.junit.jupiter.api.extension.ExtendWith(org.springframework.boot.test.system.OutputCaptureExtension.class)
@Testcontainers
@ActiveProfiles("test")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class SessionIT {
    static final String password=UUID.randomUUID().toString();
    @Container static PostgreSQLContainer pg=new PostgreSQLContainer(org.testcontainers.utility.DockerImageName.parse("pgvector/pgvector:pg17").asCompatibleSubstituteFor("postgres")).withPassword(password);
    @Container static GenericContainer<?> redis=new GenericContainer<>("redis:7-alpine").withExposedPorts(6379)
            .withEnv("REDISCLI_AUTH",password)
            .withCommand("sh","-ec","""
                while true; do
                  while test -e /tmp/offline; do sleep 0.1; done
                  redis-server --requirepass "$REDISCLI_AUTH"
                done
                """);
    @TempDir static Path keyDir;
    static JdbcTemplate sql;
    static HumanSessions.Pair previous;
    static UUID previousUser;
    static final AtomicReference<Instant> time=new AtomicReference<>(Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS));

    @TestConfiguration
    static class TestClock {
        @Bean @Primary Clock adjustable() {
            return new Clock() {
                public ZoneId getZone() { return ZoneOffset.UTC; }
                public Clock withZone(ZoneId zone) { return Clock.fixed(instant(),zone); }
                public Instant instant() { return time.get(); }
            };
        }
    }

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry r) throws Exception {
        if (sql==null) {
            Files.write(keyDir.resolve("active.pk8"),HumanKeysTest.generate(2048).getPrivate().getEncoded());
            sql=new JdbcTemplate(new DriverManagerDataSource(pg.getJdbcUrl()+(pg.getJdbcUrl().contains("?")?"&":"?")+"currentSchema=foundation,public",
                    pg.getUsername(),password));
            sql.execute("create role municipal_app login password '"+password+"'");
            sql.execute("create schema foundation");
            sql.execute("grant usage on schema foundation to municipal_app");
            var base=Flyway.configure().dataSource(pg.getJdbcUrl(),pg.getUsername(),password)
                    .schemas("foundation").target("5").load();
            assertEquals(5,base.migrate().migrationsExecuted);
            assertEquals(123711894,base.info().current().getChecksum());
        }
        r.add("JANA_TEST_KEYS",()->keyDir.toString());
        r.add("spring.datasource.url",pg::getJdbcUrl);
        r.add("spring.datasource.username",()->"municipal_app");
        r.add("spring.datasource.password",()->password);
        r.add("spring.flyway.user",pg::getUsername);
        r.add("spring.flyway.password",()->password);
        r.add("spring.data.redis.host",redis::getHost);
        r.add("spring.data.redis.port",redis::getFirstMappedPort);
        r.add("spring.data.redis.password",()->password);
    }

    @Autowired HumanSessions sessions;
    @Autowired HumanKeys keys;
    @Autowired Access access;
    @Autowired RefreshLimit limiter;
    @Autowired StringRedisTemplate cache;
    @Autowired MockMvc mvc;
    UUID user;

    static UUID insert(String text,Object... params) {
        return sql.queryForObject("insert into "+text+" returning id",UUID.class,params);
    }
    static int count(String text,Object... params) {
        return sql.queryForObject("select count(*) from "+text,Integer.class,params);
    }
    static void advance(long seconds) { time.updateAndGet(t->t.plusSeconds(seconds)); }
    static UsernamePasswordAuthenticationToken auth(Actor actor) {
        return UsernamePasswordAuthenticationToken.authenticated(actor,null,List.of());
    }
    HumanSessions.Pair open(UUID id, boolean remember) {
        return sessions.open(auth(AuthorizationIT.human(id,true)),HumanSessions.Method.OIDC,remember,"<injected>\r\n");
    }
    void use(HumanSessions.Pair pair) {
        Actor actor=sessions.authenticate(pair.access);
        assertNotNull(actor);
        SecurityContextHolder.getContext().setAuthentication(auth(actor));
    }

    @BeforeEach void setup() { user=insert("users(status) values ('ACTIVE')"); }
    @AfterEach void reset() { org.springframework.security.test.context.TestSecurityContextHolder.clearContext(); }

    @Test @Order(1) @DirtiesContext void beforeRestart(@Autowired Flyway flyway) {
        flyway.validate();
        assertEquals("18",flyway.info().current().getVersion().toString());
        previous=open(user,true);
        previousUser=user;
        advance(870);
    }

    @Test @Order(2) void afterRestart() {
        use(previous);
        assertEquals(previousUser,sessions.authenticate(previous.access).id());
        var replacement=sessions.rotate(previous.session,previous.refresh);
        assertNotNull(replacement);
        advance(30);
        assertNull(sessions.authenticate(replacement.access));
        assertNull(sessions.rotate(replacement.session,replacement.refresh));
        assertEquals(1,count("security_events where session_id=? and reason='IDLE'",previous.session));
        assertThrows(DataIntegrityViolationException.class,()->sql.update(
                "update user_sessions set status='ACTIVE',revoked_at=null,reason=null where id=?",previous.session));
    }

    @Test void schemaAndDevices() {
        var a=open(user,true);
        var b=open(user,false);
        var c=open(insert("users(status) values ('ACTIVE')"),false);
        use(a);
        assertEquals(a.session,sessions.current());
        assertEquals(2,sessions.devices().size());
        assertEquals(1,sessions.devices().stream().filter(HumanSessions.Device::current).count());
        assertTrue(sessions.devices().stream().allMatch(d->d.description().equals("Other")));
        assertEquals(2,sessions.history().size());
        assertFalse(sessions.remove(c.session));
        assertTrue(sessions.remove(b.session));
        assertNull(sessions.authenticate(b.access));
        assertNull(sessions.rotate(b.session,b.refresh));
        sessions.logout(false);
        assertNull(sessions.authenticate(a.access));
        assertNotNull(sessions.authenticate(c.access));
        assertEquals(1,count("security_events where session_id=? and reason='NEW_DEVICE'",a.session));
        assertEquals(0,count("information_schema.columns where table_schema='foundation' and column_name in ('access_token','refresh_token','private_key')"));
        assertThrows(DataIntegrityViolationException.class,()->sql.update(
                "insert into trusted_devices(user_id,description,created_at) values (?,'Browser',now())",UUID.randomUUID()));
        assertThrows(DataIntegrityViolationException.class,()->sql.update(
                "update user_sessions set status='INVALID' where id=?",c.session));
        assertThrows(DuplicateKeyException.class,()->sql.update("""
            insert into refresh_tokens(family_id,digest,issued_at,consumed_at)
            select family_id,digest,issued_at,now() from refresh_tokens where digest=?
            """,HumanSessions.digest(c.refresh)));
        assertThrows(DataIntegrityViolationException.class,()->sql.update("""
            insert into login_history(user_id,session_id,occurred_at) values (?,?,now())
            """,user,UUID.randomUUID()));
    }

    @Test void rotationReuseAndRollback() {
        var a=open(user,false);
        var b=open(user,false);
        assertNull(sessions.rotate(b.session,a.refresh));
        assertNull(sessions.rotate(a.session,"invalid"));
        sql.update("update signing_key_metadata set retired_at=now() where kid=?",keys.active);
        try {
            assertThrows(AccessDeniedException.class,()->sessions.rotate(a.session,a.refresh));
            assertNull(sessions.authenticate(a.access));
            assertEquals(1,count("refresh_tokens where digest=? and consumed_at is null",HumanSessions.digest(a.refresh)));
        } finally {
            sql.update("update signing_key_metadata set retired_at=null where kid=?",keys.active);
        }
        var next=sessions.rotate(a.session,a.refresh);
        assertNotNull(next);
        assertFalse(a.refresh.equals(next.refresh));
        assertNotNull(sessions.authenticate(next.access));
        assertNull(sessions.rotate(a.session,a.refresh));
        assertNull(sessions.authenticate(next.access));
        assertNull(sessions.rotate(a.session,next.refresh));
        assertEquals(1,count("security_events where session_id=? and reason='REUSE'",a.session));
        assertEquals(1,count("token_families where session_id=? and revoked_at is not null",a.session));
        assertNotNull(sessions.authenticate(b.access));
    }

    @Test void meaningfulActivityOnly() {
        var current=open(user,true);
        for (int i=0;i<5;i++) {
            var disposable=open(user,false);
            advance(800);
            use(current);
            assertTrue(sessions.remove(disposable.session));
            current=sessions.rotate(current.session,current.refresh);
            assertNotNull(current);
        }
        advance(899);
        use(current);
        sessions.devices();
        sessions.history();
        var background=sessions.rotate(current.session,current.refresh);
        advance(1);
        assertNull(sessions.authenticate(background.access));
    }

    @Test void identityChecks() {
        var a=open(user,false);
        assertNull(sessions.authenticate(keys.sign(UUID.randomUUID(),a.session,time.get())));
        assertNull(sessions.authenticate(keys.sign(user,UUID.randomUUID(),time.get())));
        use(a);
        assertThrows(AccessDeniedException.class,()->sessions.open(SecurityContextHolder.getContext().getAuthentication(),
                HumanSessions.Method.PASSWORD,false,"Browser"));
        Actor machine=new Actor(user,Actor.Kind.SERVICE,"ACTIVE",0,Actor.Assurance.MACHINE,null,user,
                Actor.Audience.GURU_API,Set.of(),Set.of());
        assertThrows(AccessDeniedException.class,()->sessions.open(auth(machine),HumanSessions.Method.OIDC,false,"Browser"));
        assertFalse(access.machine(Actor.Audience.GURU_API,"ai:document:ocr"));
        sql.update("update users set credential_version=1,version=version+1 where id=?",user);
        assertNull(sessions.authenticate(a.access));
        assertThrows(AccessDeniedException.class,()->open(user,false));
    }

    @Test void livePermissions() {
        var a=open(user,false);
        use(a);
        assertFalse(access.permit(Action.READ_SELF,user));
        insert("citizen_profiles(user_id) values (?)",user);
        sql.update("""
            insert into role_permissions(role_id,permission_id)
            select r.id,p.id from roles r,permissions p where r.code='CITIZEN' and p.code='identity:read_self'
            on conflict do nothing
            """);
        String grant="user_role_assignments(user_id,role_id,scope) select ?,id,'SELF' from roles where code='CITIZEN'";
        insert(grant,user);
        assertTrue(access.permit(Action.READ_SELF,user));
        sql.update("delete from user_role_assignments where user_id=?",user);
        assertFalse(access.permit(Action.READ_SELF,user));
        insert(grant,user);
        sessions.logout(true);
        assertFalse(access.permit(Action.READ_SELF,user));
        var b=open(user,false);
        sql.update("update users set status='SUSPENDED',version=version+1 where id=?",user);
        assertNull(sessions.authenticate(b.access));
        assertNull(sessions.rotate(b.session,b.refresh));
    }

    @Test void httpBoundary(org.springframework.boot.test.system.CapturedOutput output) throws Exception {
        var a=open(user,false);
        var valid=mvc.perform(get("/internal").header("Authorization","Bearer "+a.access)).andReturn();
        assertEquals(403,valid.getResponse().getStatus());
        assertNull(valid.getRequest().getSession(false));
        assertEquals(401,mvc.perform(get("/internal").param("token",a.access)).andReturn().getResponse().getStatus());
        mvc.perform(post("/api/v1/auth/refresh")).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/auth/logout")).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/auth/me").header("Origin","https://foreign.example")).andExpect(status().isForbidden());
        use(a);
        sessions.logout(false);
        reset();
        assertEquals(401,mvc.perform(get("/internal").header("Authorization","Bearer "+a.access))
                .andReturn().getResponse().getStatus());
        assertFalse(output.getAll().contains(a.access));
        assertFalse(output.getAll().contains(a.refresh));
    }

    private static <T> List<T> parallel(int n, IntFunction<T> operation) throws Exception {
        try (var pool=Executors.newFixedThreadPool(n)) {
            var start=new CyclicBarrier(n);
            var futures=IntStream.range(0,n).mapToObj(i->pool.submit(()->{
                start.await(10,TimeUnit.SECONDS);
                try { return operation.apply(i); }
                finally { SecurityContextHolder.clearContext(); }
            })).toList();
            var results=new ArrayList<T>();
            for (var f : futures) results.add(f.get(30,TimeUnit.SECONDS));
            return results;
        }
    }

    @Test void concurrentDevicesRefreshAndLogout() throws Exception {
        var devices=parallel(10,i->open(user,false));
        var a=devices.getFirst();
        use(a);
        assertEquals(10,sessions.devices().size());
        var rotated=parallel(10,i->sessions.rotate(a.session,a.refresh));
        assertEquals(1,rotated.stream().filter(Objects::nonNull).count());
        assertEquals(0,count("""
            refresh_tokens t join token_families f on f.id=t.family_id
            where f.session_id=? and t.consumed_at is null and t.revoked_at is null
            """,a.session));
        var b=devices.get(1);
        Actor actor=sessions.authenticate(b.access);
        advance(60);
        parallel(8,i->{
            SecurityContextHolder.getContext().setAuthentication(auth(actor));
            return sessions.remove(devices.get(i+2).session);
        });
        assertEquals(time.get(),sql.queryForObject("select last_activity from user_sessions where id=?",
                java.sql.Timestamp.class,b.session).toInstant());
        parallel(10,i->{
            SecurityContextHolder.getContext().setAuthentication(auth(actor));
            try { sessions.logout(true); return true; }
            catch (AccessDeniedException expected) { return false; }
        });
        assertEquals(0,count("user_sessions where user_id=? and status='ACTIVE'",user));
    }

    @Test void databaseUnavailable() throws Exception {
        var a=open(user,false);
        sql.execute("revoke select on user_sessions from municipal_app");
        try {
            assertThrows(DataAccessException.class,()->sessions.rotate(a.session,a.refresh));
            assertEquals(401,mvc.perform(get("/internal").header("Authorization","Bearer "+a.access))
                    .andReturn().getResponse().getStatus());
        } finally { sql.execute("grant select on user_sessions to municipal_app"); }
        assertNotNull(sessions.rotate(a.session,a.refresh));
    }

    @Test @Order(2147483647) void actualPostgresOutage() throws Exception {
        var pair=open(user,false);
        use(pair);
        pg.getDockerClient().stopContainerCmd(pg.getContainerId()).withTimeout(5).exec();
        assertFalse(access.permit(Action.READ_SELF,user));
        assertThrows(RuntimeException.class,()->sessions.rotate(pair.session,pair.refresh));
        assertEquals(401,mvc.perform(get("/internal").header("Authorization","Bearer "+pair.access))
                .andReturn().getResponse().getStatus());
    }

    @Test @Order(2147483646) void distributedCounterAndOutage() throws Exception {
        UUID threshold=UUID.randomUUID();
        for (int i=0;i<30;i++) assertTrue(limiter.allow(threshold));
        assertFalse(limiter.allow(threshold));
        UUID id=UUID.randomUUID();
        var values=parallel(20,i->limiter.increment(id,10));
        assertEquals(20,new HashSet<>(values).size());
        assertTrue(cache.getExpire("refresh:"+id)>0);
        UUID shortId=UUID.randomUUID();
        limiter.increment(shortId,1);
        Thread.sleep(1200);
        assertFalse(cache.hasKey("refresh:"+shortId));
        var a=open(user,false);
        var b=open(user,false);
        use(b);
        sessions.logout(false);
        var next=sessions.rotate(a.session,a.refresh);
        assertNotNull(next);
        assertEquals("1",cache.opsForValue().get("refresh:"+a.session));
        assertEquals(0,redis.execInContainer("sh","-ec","touch /tmp/offline; redis-cli shutdown nosave").getExitCode());
        try {
            assertNull(sessions.rotate(a.session,next.refresh));
            assertNull(sessions.authenticate(b.access));
            assertNull(sessions.rotate(a.session,a.refresh));
            assertNull(sessions.authenticate(next.access));
        } finally { redis.execInContainer("rm","/tmp/offline"); }
        for (int i=0;i<15 && !limiter.allow(UUID.randomUUID());i++) Thread.sleep(300);
        assertTrue(limiter.allow(UUID.randomUUID()));
        assertNull(sessions.authenticate(b.access));
        assertNull(sessions.rotate(a.session,next.refresh));
    }
}
