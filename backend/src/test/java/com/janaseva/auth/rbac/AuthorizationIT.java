package com.janaseva.auth.rbac;

import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.*;
import org.springframework.test.context.event.*;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.*;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.postgresql.PostgreSQLContainer;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static com.janaseva.auth.rbac.Action.*;

@SpringBootTest(properties="spring.datasource.hikari.connection-init-sql=SET search_path TO foundation, public")
@ActiveProfiles("test")
@AutoConfigureMockMvc
@RecordApplicationEvents
@Testcontainers
@Transactional
class AuthorizationIT {
    @Container static PostgreSQLContainer db = new PostgreSQLContainer(org.testcontainers.utility.DockerImageName.parse("pgvector/pgvector:pg17").asCompatibleSubstituteFor("postgres"))
            .withPassword(UUID.randomUUID().toString());

    @DynamicPropertySource
    static void connect(DynamicPropertyRegistry r) throws Exception {
        try (var c = db.createConnection(""); var st = c.createStatement()) {
            st.execute("create role municipal_app nologin");
            st.execute("create schema foundation");
            st.execute("grant usage on schema foundation to municipal_app");
        }
        r.add("spring.datasource.url",db::getJdbcUrl);
        r.add("spring.datasource.username",db::getUsername);
        r.add("spring.datasource.password",db::getPassword);
        r.add("spring.flyway.user",db::getUsername);
        r.add("spring.flyway.password",db::getPassword);
        r.add("spring.data.redis.host",()->"127.0.0.1");
        r.add("spring.data.redis.port",()->1);
        r.add("spring.data.redis.password",()->UUID.randomUUID().toString());
    }

    @Autowired JdbcTemplate sql;
    @Autowired Access access;
    @Autowired Directory directory;
    @Autowired MockMvc mvc;
    @Autowired ApplicationEvents events;

    UUID actor, other, city, foreign, dept, section, ward, own, local, second, otherSection,
            otherWard, otherDept, otherCity, deptBinding;

    UUID add(String clause, Object... args) {
        return sql.queryForObject("insert into " + clause + " returning id",UUID.class,args);
    }

    UUID unit(String table, String parent, UUID id) {
        return add(table+"("+parent+",code,name) values (?,upper(gen_random_uuid()::text),'test')",id);
    }

    UUID assignment(UUID officer, UUID m, UUID d, UUID s, UUID w) {
        return add("officer_assignments(officer_id,municipality_id,department_id,section_id,ward_id,scope) values (?,?,?,?,?,?)",
                officer,m,d,s,w,s==null?"DEPARTMENT":"SECTION");
    }

    void grant(String role, UUID binding, Action action) {
        sql.update("""
            insert into role_permissions(role_id,permission_id)
            select r.id,p.id from roles r, permissions p where r.code=? and p.code=?
            on conflict do nothing
            """,role,action.code);
        sql.update("""
            insert into user_role_assignments(user_id,role_id,scope,municipality_id,officer_id,assignment_id)
            select ?,r.id,r.scope,case when r.scope='MUNICIPAL' then cast(? as uuid) end,a.officer_id,a.id
            from roles r left join officer_assignments a on a.id=? where r.code=?
            on conflict do nothing
            """,actor,city,binding,role);
    }

    static Actor human(UUID id, boolean strong) {
        return new Actor(id,Actor.Kind.HUMAN,"ACTIVE",0, strong ? Actor.Assurance.MFA : Actor.Assurance.BASIC,
                null,null,null,Set.of("ROLE_SUPER_ADMIN"),Set.of());
    }

    static void login(Actor a) {
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(a,null,List.of()));
    }

    @BeforeEach void setup() {
        actor = add("users(status) values ('ACTIVE')");
        other = add("users(status) values ('ACTIVE')");
        add("citizen_profiles(user_id) values (?)",actor);
        add("admin_profiles(user_id,code) values (?,upper(gen_random_uuid()::text))",actor);
        UUID a = add("officer_profiles(user_id,code) values (?,upper(gen_random_uuid()::text))",actor);
        UUID b = add("officer_profiles(user_id,code) values (?,upper(gen_random_uuid()::text))",other);
        city = add("municipalities(code,name) values (upper(gen_random_uuid()::text),'A')");
        foreign = add("municipalities(code,name) values (upper(gen_random_uuid()::text),'B')");
        dept = unit("departments","municipality_id",city);
        UUID d2 = unit("departments","municipality_id",city);
        UUID d3 = unit("departments","municipality_id",foreign);
        section = unit("sub_departments","department_id",dept);
        ward = unit("wards","municipality_id",city);
        own = assignment(a,city,dept,section,ward);
        local = assignment(b,city,dept,section,ward);
        second = assignment(b,city,dept,section,null);
        otherSection = assignment(b,city,dept,unit("sub_departments","department_id",dept),ward);
        otherWard = assignment(b,city,dept,section,unit("wards","municipality_id",city));
        otherDept = assignment(b,city,d2,null,null);
        otherCity = assignment(b,foreign,d3,null,null);
        deptBinding = assignment(a,city,dept,null,null);
        login(human(actor,true));
    }

    @AfterEach void clear() { org.springframework.security.test.context.TestSecurityContextHolder.clearContext(); }

    @Test void ownershipAndState() {
        grant("CITIZEN",null,READ_SELF);
        assertTrue(access.permit(READ_SELF,actor));
        assertFalse(access.permit(READ_SELF,other));
        for (String state : List.of("PENDING_ACTIVATION","TEMPORARILY_LOCKED","VERIFICATION_REQUIRED","SUSPENDED","DEACTIVATED")) {
            sql.update("update users set status=?, version=version+1 where id=?",state,actor);
            assertFalse(access.permit(READ_SELF,actor));
        }
        sql.update("update users set status='ACTIVE',credential_version=1,version=version+1 where id=?",actor);
        assertFalse(access.permit(READ_SELF,actor));
        UUID absent = UUID.randomUUID();
        login(human(absent,true));
        assertFalse(access.permit(READ_SELF,absent));
    }

    @Test void realProxyAndRawCall() {
        assertTrue(AopUtils.isAopProxy(directory));
        assertThrows(AccessDeniedException.class,()->directory.require(READ_SCOPE,local));
        assertThrows(AccessDeniedException.class,()->new Directory(access).search("",1,0));
        grant("SECTION_HEAD",own,READ_SCOPE);
        sql.execute("set local role municipal_app");
        directory.require(READ_SCOPE,local);
        assertThrows(AccessDeniedException.class,()->directory.require(READ_SCOPE,otherCity));
        assertFalse(access.permit(READ_SCOPE,null));
        assertFalse(access.permit(READ_SCOPE,UUID.randomUUID()));
        assertFalse(access.permit(null,local));
        sql.execute("reset role");
        sql.update("delete from user_role_assignments where user_id=?",actor);
        assertFalse(access.permit(READ_SCOPE,local));
    }

    @Test void sectionWardAndPagination() {
        grant("SECTION_HEAD",own,READ_SCOPE);
        grant("SECTION_HEAD",own,MANAGE_OFFICER);
        assertTrue(access.permit(MANAGE_OFFICER,local));
        assertFalse(access.permit(MANAGE_OFFICER,own));
        for (UUID id : List.of(otherSection,otherWard,otherDept,otherCity,second,deptBinding))
            assertFalse(access.permit(READ_SCOPE,id));
        var first = directory.search("",1,0);
        assertEquals(2,first.total());
        assertEquals(Set.of(local,own),Set.of(first.assignments().getFirst(),directory.search("",1,1).assignments().getFirst()));
        assertEquals(2,directory.search("",1,100).total());
        assertEquals(0,directory.search("UNRELATED",5,0).total());
        String prefix = sql.queryForObject("select code from officer_profiles where user_id=?",String.class,other);
        assertEquals(List.of(local),directory.search(prefix,10,0).assignments());
        assertThrows(AccessDeniedException.class,()->directory.search("%",1,0));
        assertThrows(AccessDeniedException.class,()->directory.search("",101,0));
        login(human(actor,false));
        assertFalse(access.permit(MANAGE_OFFICER,local));
    }

    @Test void grantsNeverMix() {
        grant("SECTION_HEAD",own,MANAGE_OFFICER);
        grant("DEPARTMENT_HEAD",deptBinding,READ_SCOPE);
        assertTrue(access.permit(READ_SCOPE,otherSection));
        assertFalse(access.permit(READ_SCOPE,otherDept));
        assertFalse(access.permit(MANAGE_OFFICER,otherSection));
        grant("DEPARTMENT_HEAD",deptBinding,MANAGE_OFFICER);
        assertTrue(access.permit(MANAGE_OFFICER,otherSection));
        assertFalse(access.permit(MANAGE_OFFICER,otherDept));
    }

    @Test void widerSearchIsStillScoped() {
        grant("DEPARTMENT_HEAD",deptBinding,READ_SCOPE);
        var department = directory.search("",100,0);
        assertTrue(department.assignments().contains(otherSection));
        assertFalse(department.assignments().contains(otherDept));
        assertFalse(department.assignments().contains(otherCity));
        assertEquals(6,department.total());
        grant("MUNICIPAL_ADMIN",null,READ_SCOPE);
        var municipal = directory.search("",100,0);
        assertTrue(municipal.assignments().contains(otherDept));
        assertFalse(municipal.assignments().contains(otherCity));
        assertEquals(7,municipal.total());
    }

    @Test void explicitAdministration() {
        grant("SECURITY_ADMIN",null,REVIEW_SECURITY);
        assertTrue(access.permit(REVIEW_SECURITY,local));
        assertFalse(access.permit(REVIEW_SECURITY,otherCity));
        grant("SECURITY_ADMIN",null,MANAGE_OFFICER);
        assertFalse(access.permit(MANAGE_OFFICER,local));
        grant("MUNICIPAL_ADMIN",null,MANAGE_OFFICER);
        assertTrue(access.permit(MANAGE_OFFICER,otherDept));
        assertFalse(access.permit(MANAGE_OFFICER,otherCity));
        assertFalse(access.permit(REVIEW_GLOBAL,null));
        grant("SUPER_ADMIN",null,REVIEW_GLOBAL);
        assertTrue(access.permit(REVIEW_GLOBAL,null));
        assertFalse(access.permit(REVIEW_GLOBAL,otherCity));
        assertFalse(access.permit(READ_SCOPE,otherCity));
        assertFalse(access.machine(Actor.Audience.GURU_API,"ai:grievance:analyze"));
        login(human(actor,false));
        assertFalse(access.permit(REVIEW_GLOBAL,null));
    }

    @Test void assignedOnly() {
        grant("OFFICER",own,WORK_ASSIGNED);
        grant("OFFICER",own,MANAGE_OFFICER);
        assertTrue(access.permit(WORK_ASSIGNED,own));
        assertFalse(access.permit(WORK_ASSIGNED,local));
        assertFalse(access.permit(MANAGE_OFFICER,local));
    }

    @Test void untrustedAuthorityAndGuestCannotGrant() {
        grant("CITIZEN",null,READ_SELF);
        login(new Actor(actor,Actor.Kind.GUEST,"ACTIVE",0,Actor.Assurance.BASIC,null,null,null,
                Set.of("identity:read_self"),Set.of()));
        assertFalse(access.permit(READ_SELF,actor));
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                "SUPER_ADMIN",null,List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_SUPER_ADMIN"))));
        assertFalse(access.permit(REVIEW_GLOBAL,null));
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.unauthenticated(
                human(actor,true),null));
        assertFalse(access.permit(READ_SELF,actor));
    }

    @Test void noHeaderAuthentication() throws Exception {
        org.springframework.security.test.context.TestSecurityContextHolder.clearContext();
        mvc.perform(get("/api/ai").header("X-User-Id",actor).header("X-Role","SUPER_ADMIN")
                .param("owner",actor.toString())).andExpect(status().isUnauthorized())
                .andExpect(content().string("{\"status\":401}"));
        assertTrue(events.stream(Decision.class).anyMatch(e -> e.permission().equals("HTTP_ACCESS")
                && e.actor()==null && !e.allowed()));
        assertFalse(access.permit(READ_SELF,actor));
    }

    @Test void machineBoundaries() {
        String scope = "ai:document:extract";
        UUID id = add("service_accounts(code,status,audience,secret_digest) values ('WORKER','ACTIVE','GURU_API',?)","a".repeat(64));
        add("service_permissions(service_id,audience,permission) values (?,'GURU_API',?)",id,scope);
        UUID callback = add("service_accounts(code,status,audience,secret_digest) values ('CALLER','ACTIVE','JANA_CALLBACK',?)","e".repeat(64));
        add("service_permissions(service_id,audience,permission) values (?,'JANA_CALLBACK','ai:result:return')",callback);
        sql.execute("set local role municipal_app");
        login(service(callback,Actor.Audience.JANA_CALLBACK));
        assertTrue(access.machine(Actor.Audience.JANA_CALLBACK,"ai:result:return"));
        assertFalse(access.machine(Actor.Audience.GURU_API,scope));
        login(new Actor(id,Actor.Kind.SERVICE,"ACTIVE",0,Actor.Assurance.MACHINE,null,id,
                Actor.Audience.GURU_API,Set.of(),Set.of()));
        assertFalse(access.machine(Actor.Audience.GURU_API,scope));
        login(service(id,Actor.Audience.GURU_API));
        assertTrue(access.machine(Actor.Audience.GURU_API,scope));
        assertFalse(access.machine(Actor.Audience.GURU_API,"ai:document:ocr"));
        assertFalse(access.machine(Actor.Audience.JANA_CALLBACK,scope));
        assertFalse(access.permit(REVIEW_GLOBAL,null));
        for (String forbidden : List.of("application:approve","application:reject","identity:manage_officer",
                "credentials:read","ai:result:return","private-marker"))
            assertFalse(access.machine(Actor.Audience.GURU_API,forbidden));
        assertFalse(events.stream(Decision.class).anyMatch(e -> e.toString().contains("private-marker")));
        sql.execute("reset role");
        sql.update("update service_accounts set status='SUSPENDED',version=1 where id=?",id);
        assertFalse(access.machine(Actor.Audience.GURU_API,scope));
    }

    private Actor service(UUID id,Actor.Audience audience) {
        return new Actor(id,Actor.Kind.SERVICE,"ACTIVE",0,Actor.Assurance.MACHINE,null,id,audience,
                MachineScopes.ALL,Set.of());
    }

    @Test void eventMetadata() {
        grant("SECTION_HEAD",own,READ_SCOPE);
        UUID correlation = UUID.randomUUID();
        try (var ignored = org.slf4j.MDC.putCloseable("correlation",correlation.toString())) {
            assertTrue(access.permit(READ_SCOPE,local));
            assertFalse(access.permit(READ_SCOPE,otherWard));
        }
        var list = events.stream(Decision.class).toList();
        assertEquals(2,list.size());
        assertEquals(ward,list.getFirst().jurisdiction().ward());
        var denial = list.getLast();
        assertEquals(actor,denial.actor());
        assertEquals(correlation,denial.correlation());
        assertEquals(Decision.Reason.FORBIDDEN,denial.reason());
        assertNull(denial.jurisdiction());
        assertFalse(denial.allowed());
    }

    @Test void databaseFailureDenies() {
        grant("CITIZEN",null,READ_SELF);
        assertTrue(access.permit(READ_SELF,actor));

        sql.execute("revoke select on roles from municipal_app");
        sql.execute("set local role municipal_app");
        assertFalse(access.permit(READ_SELF,actor));
        assertEquals(Decision.Reason.UNAVAILABLE,events.stream(Decision.class).toList().getLast().reason());
    }

    @Test @Transactional(propagation=Propagation.NOT_SUPPORTED)
    void committedRevocationAcrossThreads() throws Exception {
        grant("CITIZEN",null,READ_SELF);
        var start = new CountDownLatch(1);
        var changed = new CountDownLatch(1);
        try (var pool = Executors.newSingleThreadExecutor()) {
            var future = pool.submit(() -> {
                login(human(actor,false));
                try {
                    assertTrue(access.permit(READ_SELF,actor));
                    start.countDown();
                    assertTrue(changed.await(10,TimeUnit.SECONDS));
                    assertFalse(access.permit(READ_SELF,actor));
                } finally { clear(); }
                return true;
            });
            assertTrue(start.await(10,TimeUnit.SECONDS));
            assertEquals(1,sql.update("delete from role_permissions where role_id=(select id from roles where code='CITIZEN')"));
            changed.countDown();
            assertTrue(future.get(15,TimeUnit.SECONDS));
        }
    }
}
