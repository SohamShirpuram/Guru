package com.janaseva.search;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.janaseva.ai.GuruGatewayService;
import com.janaseva.audit.BusinessAuditService;
import com.janaseva.auth.security.Gateway;
import com.janaseva.common.AppLanguage;
import com.janaseva.common.BusinessException;
import com.janaseva.common.FeatureFlags;
import com.janaseva.grievance.DuplicateDetectionService;
import com.janaseva.grievance.GrievanceService;
import com.janaseva.queue.QueueService;
import java.time.Clock;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

@ActiveProfiles("test")
@AutoConfigureMockMvc
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"JANA_ORIGINS=https://trusted.example", "jana.features.business-api-enabled=true"})
class ConventionalSearchAndGatewayIT {
    static final String PASSWORD = UUID.randomUUID().toString();

    @Container
    static final PostgreSQLContainer db = new PostgreSQLContainer(
            DockerImageName.parse("pgvector/pgvector:pg17").asCompatibleSubstituteFor("postgres"))
            .withPassword(PASSWORD);

    @Container
    static final GenericContainer<?> cache = new GenericContainer<>("redis:7-alpine")
            .withExposedPorts(6379)
            .withCommand("redis-server", "--requirepass", PASSWORD);

    @DynamicPropertySource
    static void connections(DynamicPropertyRegistry r) {
        r.add("spring.flyway.user", db::getUsername);
        r.add("spring.flyway.password", db::getPassword);
        r.add("spring.datasource.url", db::getJdbcUrl);
        r.add("spring.datasource.username", db::getUsername);
        r.add("spring.datasource.password", db::getPassword);
        r.add("spring.data.redis.host", cache::getHost);
        r.add("spring.data.redis.port", cache::getFirstMappedPort);
        r.add("spring.data.redis.password", () -> PASSWORD);
    }

    @Autowired JdbcTemplate jdbc;
    @Autowired com.janaseva.category.CategoryService categories;
    @Autowired GrievanceService grievances;
    @Autowired HybridSearchService search;
    @Autowired DuplicateDetectionService duplicates;
    @Autowired GuruGatewayService guruGateway;
    @Autowired StringRedisTemplate redisTemplate;
    @Autowired QueueService queueService;
    @Autowired BusinessAuditService businessAudit;
    @Autowired MockMvc mvc;

    @Test
    void conventionalSearchDuplicateDetectionAndGateways() throws Exception {
        UUID muniId = UUID.randomUUID();
        UUID wardId = UUID.randomUUID();
        UUID deptId = UUID.randomUUID();
        UUID citizenA = UUID.randomUUID();
        UUID citizenB = UUID.randomUUID();

        jdbc.update("insert into foundation.municipalities(id, code, name) values (?, ?, ?)",
                muniId, "PUNE-" + muniId.toString().substring(0, 6).toUpperCase(), "Pune Municipal");
        jdbc.update("insert into foundation.wards(id, municipality_id, code, name) values (?, ?, ?, ?)",
                wardId, muniId, "W01", "Shivajinagar");
        jdbc.update("insert into foundation.departments(id, municipality_id, code, name) values (?, ?, ?, ?)",
                deptId, muniId, "WATER", "Water Supply");
        UUID catPipe = categories.createCategory(null, new com.janaseva.category.CategoryService.CreateCategoryCommand(
                muniId, null, "PIPE_LEAK_" + muniId.toString().substring(0, 4).toUpperCase(),
                "Water Pipeline Leak", "पाणी पुरवठा गळती", "पानी पाइपलाइन रिसाव",
                deptId, null, "MODERATE", true, 24, 48));
        UUID catLight = categories.createCategory(null, new com.janaseva.category.CategoryService.CreateCategoryCommand(
                muniId, null, "STREET_LIGHT_" + muniId.toString().substring(0, 4).toUpperCase(),
                "Streetlight Outage", "दिवाबत्ती बंद", "स्ट्रीटलाइट खराब",
                deptId, null, "MINOR", true, 24, 48));

        var g1 = grievances.submit(new GrievanceService.SubmitCommand(
                muniId, wardId, catPipe, null, citizenA, "CITIZEN", null,
                "Broken drinking water pipe near market",
                "Clean drinking water is leaking heavily on the main road",
                "MANUAL", AppLanguage.EN, "Main Road", null, null, "[]", "MODERATE", null, null), null);

        var g2 = grievances.submit(new GrievanceService.SubmitCommand(
                muniId, wardId, catPipe, null, citizenA, "CITIZEN", null,
                "Broken drinking water pipe near market",
                "Clean drinking water is leaking heavily on main road",
                "MANUAL", AppLanguage.EN, "Main Road", null, null, "[]", "MODERATE", null, null), null);

        var gOtherUser = grievances.submit(new GrievanceService.SubmitCommand(
                muniId, wardId, catLight, null, citizenB, "CITIZEN", null,
                "Streetlight pole damaged", "Lamp post is dark at night",
                "MANUAL", AppLanguage.EN, "Park Lane", null, null, "[]", "MINOR", null, null), null);

        // 1. Exact publicRef precedence
        var exactHits = search.searchGrievances(citizenA, false,
                new HybridSearchService.SearchFilter(g1.publicRef(), muniId, null, null, null, null, null, null, 0, 10));
        assertFalse(exactHits.isEmpty());
        assertEquals(g1.id(), exactHits.getFirst().id());
        assertEquals("EXACT", exactHits.getFirst().matchSource());

        // 2. FTS + pg_trgm fuzzy + cross-user isolation
        var fuzzyHits = search.searchGrievances(citizenA, false,
                new HybridSearchService.SearchFilter("water pipelin leking", muniId, null, null, null, null, null, null, 0, 10));
        assertFalse(fuzzyHits.isEmpty());
        assertTrue(fuzzyHits.stream().noneMatch(h -> h.id().equals(gOtherUser.id())));

        // 3. SQLi safety
        var sqliHits = search.searchGrievances(citizenA, false,
                new HybridSearchService.SearchFilter("' OR 1=1 --; DROP TABLE foundation.grievances;", muniId, null, null, null, null, null, null, 0, 10));
        assertTrue(sqliHits.stream().noneMatch(h -> h.id().equals(gOtherUser.id())));

        // 4. Unicode Devanagari normalization preserved & duplicate detection
        assertEquals("पाणी पुरवठा गळती", DuplicateDetectionService.normalizeText("पाणी पुरवठा गळती!!"));
        var dups = duplicates.detectCandidates(g2.id());
        assertTrue(dups.contains(g1.id()));
        assertFalse(dups.contains(gOtherUser.id()));

        // 5. Trusted proxy IP spoofing prevention
        var spoofedReq = new MockHttpServletRequest();
        spoofedReq.setRemoteAddr("198.51.100.25");
        spoofedReq.addHeader("X-Forwarded-For", "127.0.0.1");
        assertEquals("198.51.100.25", Gateway.resolveClientIp(spoofedReq, Set.of("10.0.0.1")));

        var trustedReq = new MockHttpServletRequest();
        trustedReq.setRemoteAddr("10.0.0.1");
        trustedReq.addHeader("CF-Connecting-IP", "203.0.113.42");
        assertEquals("203.0.113.42", Gateway.resolveClientIp(trustedReq, Set.of("10.0.0.1")));

        // 6. Outgoing GURU AI Gateway (MOCK in test profile + DISABLED fallback + credential rejection + SSRF fallback)
        var mockRes = guruGateway.assess("GRIEVANCE", g1.id(), GuruGatewayService.Capability.SUMMARIZATION, "Water leak");
        assertEquals("MOCK", mockRes.mode());

        var disabledFlags = new FeatureFlags();
        disabledFlags.setAiMode("DISABLED");
        var disabledGuru = new GuruGatewayService(jdbc, disabledFlags, Clock.systemUTC(), "", "guru-v3", "", 500);
        assertEquals("DISABLED", disabledGuru.assess("GRIEVANCE", g1.id(), GuruGatewayService.Capability.SUMMARIZATION, "Water leak").mode());
        assertThrows(BusinessException.class, () -> guruGateway.assess(
                "GRIEVANCE", g1.id(), GuruGatewayService.Capability.SUMMARIZATION, "Bearer secret-jwt-token"));

        var liveFlags = new FeatureFlags();
        liveFlags.setGuruAiEnabled(true);
        liveFlags.setAiMode("LIVE");
        var ssrfGuru = new GuruGatewayService(jdbc, liveFlags, Clock.systemUTC(), "http://127.0.0.1:9999", "guru-v3", "tok", 500);
        var fallback = ssrfGuru.assess("GRIEVANCE", g1.id(), GuruGatewayService.Capability.SUMMARIZATION, "Water leak");
        assertEquals("FALLBACK", fallback.status());

        // MockRestServiceServer LIVE inference validation + malformed response fallback
        RestClient.Builder rcBuilder = RestClient.builder();
        MockRestServiceServer mockServer = MockRestServiceServer.bindTo(rcBuilder).build();
        mockServer.expect(org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo(
                "https://93.184.215.14/internal/v1/assess"))
                .andRespond(org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess(
                        "{\"modelVersion\":\"guru-v3-qwen\",\"confidence\":0.91}",
                        org.springframework.http.MediaType.APPLICATION_JSON));
        var liveGuru = new GuruGatewayService(jdbc, liveFlags, Clock.systemUTC(),
                "https://93.184.215.14", "guru-v3", "tok", 500);
        liveGuru.setClientForTest(rcBuilder.build());
        var liveOk = liveGuru.assess("GRIEVANCE", g1.id(), GuruGatewayService.Capability.SUMMARIZATION, "Water leak");
        assertEquals("COMPLETED", liveOk.status());
        assertEquals("LIVE", liveOk.mode());
        assertTrue(liveOk.humanReviewRequired());
        mockServer.verify();

        RestClient.Builder badBuilder = RestClient.builder();
        MockRestServiceServer badServer = MockRestServiceServer.bindTo(badBuilder).build();
        badServer.expect(org.springframework.test.web.client.ExpectedCount.manyTimes(),
                org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo(
                        "https://93.184.215.14/internal/v1/assess"))
                .andRespond(org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess(
                        "{\"modelVersion\":\"guru-v3-qwen\",\"confidence\":1.8}",
                        org.springframework.http.MediaType.APPLICATION_JSON));
        liveGuru.setClientForTest(badBuilder.build());
        var badFallback = liveGuru.assess("GRIEVANCE", g1.id(), GuruGatewayService.Capability.SUMMARIZATION, "Water leak");
        assertEquals("FALLBACK", badFallback.status());

        // 7. Concurrent search
        try (var pool = Executors.newFixedThreadPool(8)) {
            List<Future<List<HybridSearchService.SearchHit>>> futures = new java.util.ArrayList<>();
            for (int i = 0; i < 16; i++) {
                futures.add(pool.submit(() -> search.searchGrievances(citizenA, false,
                        new HybridSearchService.SearchFilter("water pipe", muniId, null, null, null, null, null, null, 0, 10))));
            }
            for (var f : futures) {
                assertFalse(f.get().isEmpty());
            }
        }

        // 8. Unauthenticated search & /auth/me endpoints blocked
        mvc.perform(get("/api/v1/search/grievances").param("query", "water"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void pgvectorStorageCosineHybridSearchAndSemanticDuplicates() {
        // Default keeps live semantic search disabled until real embedding source is ready
        assertFalse(search.isVectorEnabled());

        // Verify HNSW index and vector extension exist in PostgreSQL 17
        Integer extCount = jdbc.queryForObject(
                "select count(*) from pg_extension where extname = 'vector'", Integer.class);
        assertEquals(1, extCount);
        Integer hnswCount = jdbc.queryForObject(
                "select count(*) from pg_indexes where schemaname = 'foundation' and indexname = 'idx_grievances_embedding_hnsw'",
                Integer.class);
        assertEquals(1, hnswCount);

        UUID muniId = UUID.randomUUID();
        UUID wardId = UUID.randomUUID();
        UUID deptId = UUID.randomUUID();
        UUID citizenA = UUID.randomUUID();
        UUID citizenB = UUID.randomUUID();

        jdbc.update("insert into foundation.municipalities(id, code, name) values (?, ?, ?)",
                muniId, "VEC-" + muniId.toString().substring(0, 6).toUpperCase(), "Vector Test City");
        jdbc.update("insert into foundation.wards(id, municipality_id, code, name) values (?, ?, ?, ?)",
                wardId, muniId, "W02", "Kothrud");
        jdbc.update("insert into foundation.departments(id, municipality_id, code, name) values (?, ?, ?, ?)",
                deptId, muniId, "ROADS", "Roads");
        UUID catRoad = categories.createCategory(null, new com.janaseva.category.CategoryService.CreateCategoryCommand(
                muniId, null, "POTHOLE_" + muniId.toString().substring(0, 4).toUpperCase(),
                "Road Pothole", "रस्त्यावरील खड्डा", "सड़क का गड्ढा",
                deptId, null, "MODERATE", true, 24, 48));

        var gVec1 = grievances.submit(new GrievanceService.SubmitCommand(
                muniId, wardId, catRoad, null, citizenA, "CITIZEN", null,
                "Deep crater on Paud Road", "Vehicle axle damaged near signal",
                "MANUAL", AppLanguage.EN, "Paud Road", null, null, "[]", "MODERATE", null, null), null);
        var gVec2 = grievances.submit(new GrievanceService.SubmitCommand(
                muniId, wardId, catRoad, null, citizenA, "CITIZEN", null,
                "रस्त्यावर मोठा खड्डा", "पावसामुळे रस्ता खराब झाला आहे",
                "MANUAL", AppLanguage.MR, "Paud Road", null, null, "[]", "MODERATE", null, null), null);
        var gNoVec = grievances.submit(new GrievanceService.SubmitCommand(
                muniId, wardId, catRoad, null, citizenA, "CITIZEN", null,
                "Pothole near bus stop", "Needs urgent asphalt repair",
                "MANUAL", AppLanguage.EN, "Paud Road", null, null, "[]", "MODERATE", null, null), null);
        var gOtherCitizen = grievances.submit(new GrievanceService.SubmitCommand(
                muniId, wardId, catRoad, null, citizenB, "CITIZEN", null,
                "Deep crater on Paud Road", "Another user complaint",
                "MANUAL", AppLanguage.EN, "Paud Road", null, null, "[]", "MODERATE", null, null), null);

        var vectorSearch = new HybridSearchService(jdbc, redisTemplate, true);
        var semanticDup = new DuplicateDetectionService(jdbc, queueService, grievances, businessAudit, true);

        float[] roadAxis = syntheticUnitVector(0, 1.0f, 1, 0.1f);
        float[] nearRoadAxis = syntheticUnitVector(0, 0.99f, 1, 0.14f);
        float[] orthogonalAxis = syntheticUnitVector(10, 1.0f, 11, 0.0f);

        // Safe embedding storage with model-version metadata
        vectorSearch.upsertGrievanceEmbedding(gVec1.id(), roadAxis, "guru-embed-test-v1");
        vectorSearch.upsertGrievanceEmbedding(gVec2.id(), nearRoadAxis, "guru-embed-test-v1");
        vectorSearch.upsertGrievanceEmbedding(gOtherCitizen.id(), roadAxis, "guru-embed-test-v1");
        // Reject invalid dimensions
        assertThrows(IllegalArgumentException.class,
                () -> vectorSearch.upsertGrievanceEmbedding(gVec1.id(), new float[] {1.0f, 2.0f}, "v1"));

        String storedModel = jdbc.queryForObject(
                "select embedding_model_version from foundation.grievances where id = ?",
                String.class, gVec1.id());
        assertEquals("guru-embed-test-v1", storedModel);

        // Cosine similarity search scoped to citizenA excludes citizenB
        var citizenHits = vectorSearch.searchGrievances(citizenA, false,
                new HybridSearchService.SearchFilter(null, muniId, null, null, null, null, null, null, 0, 10),
                roadAxis);
        assertEquals(2, citizenHits.size());
        assertTrue(citizenHits.stream().allMatch(h -> h.id().equals(gVec1.id()) || h.id().equals(gVec2.id())));

        // Privileged officer scope sees citizenB as well
        var officerHits = vectorSearch.searchGrievances(UUID.randomUUID(), true,
                new HybridSearchService.SearchFilter(null, muniId, null, null, null, null, null, null, 0, 10),
                roadAxis);
        assertTrue(officerHits.stream().anyMatch(h -> h.id().equals(gOtherCitizen.id())));

        // Hybrid keyword + vector search still finds gNoVec (embedding IS NULL) via keyword FTS
        var hybridHits = vectorSearch.searchGrievances(citizenA, false,
                new HybridSearchService.SearchFilter("asphalt repair", muniId, null, null, null, null, null, null, 0, 10),
                orthogonalAxis);
        assertTrue(hybridHits.stream().anyMatch(h -> h.id().equals(gNoVec.id())));

        // Semantic duplicate detection flags cross-language gVec2 <-> gVec1 with source 'AI'
        var semDups = semanticDup.detectCandidates(gVec2.id());
        assertTrue(semDups.contains(gVec1.id()));
        Integer aiFlagCount = jdbc.queryForObject(
                "select count(*) from foundation.duplicate_flags where grievance_id = ? and candidate_grievance_id = ? and source = 'AI'",
                Integer.class, gVec2.id(), gVec1.id());
        assertEquals(1, aiFlagCount);
    }

    private static float[] syntheticUnitVector(int idxA, float valA, int idxB, float valB) {
        float[] v = new float[HybridSearchService.EMBEDDING_DIM];
        v[idxA] = valA;
        v[idxB] = valB;
        return v;
    }
}
