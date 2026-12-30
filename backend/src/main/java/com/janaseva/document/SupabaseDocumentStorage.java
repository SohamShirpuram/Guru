package com.janaseva.document;

import com.janaseva.common.BusinessException;
import java.net.URI;
import java.time.Duration;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Phase I: Supabase Storage HTTPS client for private bucket object upload, download, signed URLs, and deletion.
 * Secret key is never exposed to clients, frontend, or AI services.
 */
@Component
public class SupabaseDocumentStorage {
    private final String baseUrl;
    private final String secretKey;
    private final String bucket;
    private final RestClient client;

    public SupabaseDocumentStorage(
            @Value("${SUPABASE_URL:}") String baseUrl,
            @Value("${SUPABASE_SECRET_KEY:}") String secretKey,
            @Value("${SUPABASE_STORAGE_BUCKET:GURU}") String bucket) {
        this.baseUrl = baseUrl == null ? "" : baseUrl.strip().replaceAll("/+$", "");
        this.secretKey = secretKey == null ? "" : secretKey;
        this.bucket = (bucket == null || bucket.isBlank()) ? "GURU" : bucket.strip();
        if (!this.baseUrl.isEmpty()) {
            URI uri = URI.create(this.baseUrl);
            if (!"https".equals(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null) {
                throw new IllegalStateException("SUPABASE_URL must be a valid HTTPS URL without userinfo");
            }
        }
        var rf = new SimpleClientHttpRequestFactory();
        rf.setConnectTimeout(Duration.ofSeconds(3));
        rf.setReadTimeout(Duration.ofSeconds(10));
        this.client = RestClient.builder().requestFactory(rf).build();
    }

    public boolean isConfigured() {
        return !baseUrl.isEmpty() && !secretKey.isBlank();
    }

    public void upload(String objectKey, String mimeType, byte[] content) {
        requireConfigured();
        String safeKey = sanitizeKey(objectKey);
        client.post()
                .uri(baseUrl + "/storage/v1/object/" + bucket + "/" + safeKey)
                .header("Authorization", "Bearer " + secretKey)
                .header("apikey", secretKey)
                .contentType(MediaType.parseMediaType(mimeType))
                .body(content)
                .retrieve()
                .toBodilessEntity();
    }

    public byte[] download(String objectKey) {
        requireConfigured();
        String safeKey = sanitizeKey(objectKey);
        return client.get()
                .uri(baseUrl + "/storage/v1/object/authenticated/" + bucket + "/" + safeKey)
                .header("Authorization", "Bearer " + secretKey)
                .header("apikey", secretKey)
                .retrieve()
                .body(byte[].class);
    }

    public String createSignedUrl(String objectKey, int expiresInSeconds) {
        requireConfigured();
        int bounded = Math.max(30, Math.min(300, expiresInSeconds));
        String safeKey = sanitizeKey(objectKey);
        @SuppressWarnings("unchecked")
        Map<String, Object> body = client.post()
                .uri(baseUrl + "/storage/v1/object/sign/" + bucket + "/" + safeKey)
                .header("Authorization", "Bearer " + secretKey)
                .header("apikey", secretKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("expiresIn", bounded))
                .retrieve()
                .body(Map.class);
        if (body == null || body.get("signedURL") == null) {
            throw new BusinessException(HttpStatus.BAD_GATEWAY, "STORAGE_SIGN_FAILED", "Failed to create signed URL");
        }
        return baseUrl + "/storage/v1" + body.get("signedURL");
    }

    public void delete(String objectKey) {
        requireConfigured();
        String safeKey = sanitizeKey(objectKey);
        client.delete()
                .uri(baseUrl + "/storage/v1/object/" + bucket + "/" + safeKey)
                .header("Authorization", "Bearer " + secretKey)
                .header("apikey", secretKey)
                .retrieve()
                .toBodilessEntity();
    }

    private void requireConfigured() {
        if (!isConfigured()) {
            throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE, "SUPABASE_NOT_CONFIGURED",
                    "Supabase Storage is not configured");
        }
    }

    private static String sanitizeKey(String key) {
        if (key == null || key.isBlank() || key.contains("..") || key.startsWith("/") || key.contains("\\")) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_STORAGE_KEY", "Invalid object key");
        }
        return key;
    }

    RestClient restClient() { return client; }
}
