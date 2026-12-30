package com.janaseva.ai;

import com.janaseva.common.BusinessException;
import com.janaseva.common.FeatureFlags;
import com.janaseva.common.IdempotencyService;
import com.janaseva.common.ResilienceExecutor;
import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;

/**
 * Module 16: GURU V3 AI Integration Gateway supporting MOCK, LIVE, and DISABLED modes.
 */
@Service
public class GuruGatewayService {
    public enum Capability {
        CONVERSATION, SPEECH_TRANSCRIPTION, COMPLAINT_EXTRACTION, CATEGORY_RECOMMENDATION,
        DEPARTMENT_RECOMMENDATION, SEVERITY_RECOMMENDATION, MISSING_INFO_DETECTION,
        SUMMARIZATION, DUPLICATE_SIMILARITY, RESOLUTION_TIME_RECOMMENDATION,
        OCR, DOCUMENT_EXTRACTION, DOCUMENT_CONSISTENCY, KNOWLEDGE_RETRIEVAL, WORKFLOW_ASSESSMENT
    }

    public record AiResult(UUID assessmentId, Capability capability, String mode, String modelVersion,
                           double confidence, boolean simulated, boolean humanReviewRequired,
                           String status, String payloadJson) {}

    private static final int MAX_PAYLOAD_BYTES = 32_768;
    private final JdbcTemplate db;
    private final FeatureFlags flags;
    private final ResilienceExecutor breaker;
    private RestClient client;
    private final String baseUrl;
    private final String modelId;
    private final String apiToken;

    public GuruGatewayService(JdbcTemplate db, FeatureFlags flags, Clock clock,
                              @Value("${jana.ai.base-url:${GURU_AI_BASE_URL:}}") String baseUrl,
                              @Value("${jana.ai.model-id:${GURU_AI_MODEL_ID:guru-v3}}") String modelId,
                              @Value("${jana.ai.api-token:${GURU_AI_API_TOKEN:}}") String apiToken,
                              @Value("${jana.ai.timeout-ms:3000}") int timeoutMs) {
        this.db = db;
        this.flags = flags;
        this.breaker = new ResilienceExecutor(3, 30_000, clock);
        this.baseUrl = baseUrl == null ? "" : baseUrl.strip().replaceAll("/+$", "");
        this.modelId = modelId == null ? "guru-v3" : modelId.strip();
        this.apiToken = apiToken == null ? "" : apiToken.strip();
        var rf = new SimpleClientHttpRequestFactory();
        rf.setConnectTimeout(Duration.ofMillis(timeoutMs));
        rf.setReadTimeout(Duration.ofMillis(timeoutMs));
        this.client = RestClient.builder().requestFactory(rf).build();
    }

    public void setClientForTest(RestClient client) {
        this.client = client;
    }

    @Transactional
    public AiResult assess(String pipeline, UUID resourceId, Capability capability, String minimizedInput) {
        if (minimizedInput == null || minimizedInput.length() > MAX_PAYLOAD_BYTES) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "AI_INPUT_TOO_LARGE", "Input exceeds size limit");
        }
        String lower = minimizedInput.toLowerCase();
        if (lower.contains("password") || lower.contains("bearer ") || lower.contains("refresh_token")) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "SENSITIVE_DATA_PROHIBITED",
                    "Credentials and tokens must never be sent to AI");
        }

        String mode = flags.getAiMode();
        UUID corr = correlation();
        String digest = IdempotencyService.sha256(pipeline + "|" + resourceId + "|" + capability + "|" + minimizedInput);

        AiResult result = switch (mode) {
            case "DISABLED" -> fallbackResult(capability, "DISABLED");
            case "MOCK" -> mockResult(capability);
            case "LIVE" -> breaker.executeWithRetry(2, () -> callLive(capability, minimizedInput, corr),
                    () -> fallbackResult(capability, "LIVE"));
            default -> fallbackResult(capability, "DISABLED");
        };

        UUID id = UUID.randomUUID();
        db.update("""
            insert into foundation.ai_assessments(
                id, pipeline, resource_id, capability, mode, model_version, correlation_id,
                request_digest, response_json, confidence, human_review_required, status)
            values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """, id, pipeline, resourceId, capability.name(), result.mode(), result.modelVersion(),
                corr, digest, result.payloadJson(), result.confidence(), result.humanReviewRequired(), result.status());

        return new AiResult(id, capability, result.mode(), result.modelVersion(), result.confidence(),
                result.simulated(), result.humanReviewRequired(), result.status(), result.payloadJson());
    }

    private AiResult callLive(Capability capability, String input, UUID corr) {
        if (baseUrl.isEmpty()) {
            throw new IllegalStateException("Live AI base URL not configured");
        }
        com.janaseva.auth.security.OutboundUrlValidator.validateHttpsPublic(baseUrl, null);
        var reqSpec = client.post()
                .uri(baseUrl + "/internal/v1/assess")
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-Correlation-ID", corr.toString());
        if (!apiToken.isBlank()) {
            reqSpec = reqSpec.header("Authorization", "Bearer " + apiToken);
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> resp = reqSpec
                .body(Map.of("modelId", modelId, "capability", capability.name(), "input", input))
                .retrieve()
                .body(Map.class);
        if (resp == null || resp.get("modelVersion") == null || resp.get("confidence") == null) {
            throw new IllegalStateException("Malformed AI response");
        }
        double conf = ((Number) resp.get("confidence")).doubleValue();
        if (conf < 0.0 || conf > 1.0) {
            throw new IllegalStateException("Invalid AI confidence");
        }
        return new AiResult(null, capability, "LIVE", resp.get("modelVersion").toString(),
                conf, false, true, "COMPLETED", resp.toString());
    }

    private static AiResult mockResult(Capability capability) {
        return new AiResult(null, capability, "MOCK", "qwen3-4b-guru-mock-v1",
                0.85, true, true, "COMPLETED",
                "{\"simulated\":true,\"capability\":\"" + capability.name() + "\",\"recommendation\":\"REVIEW\"}");
    }

    private static AiResult fallbackResult(Capability capability, String mode) {
        return new AiResult(null, capability, mode, "none",
                0.0, false, true, "FALLBACK",
                "{\"fallback\":true,\"reason\":\"AI unavailable\"}");
    }

    private static UUID correlation() {
        try { return UUID.fromString(Objects.toString(MDC.get("correlation"), "")); }
        catch (IllegalArgumentException ex) { return UUID.randomUUID(); }
    }
}
