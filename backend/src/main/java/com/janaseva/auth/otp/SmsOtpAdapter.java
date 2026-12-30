package com.janaseva.auth.otp;

import com.janaseva.auth.identity.Identifiers;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

/**
 * Provider-independent HTTPS SMS adapter with DLT template support, trusted-host validation,
 * bounded timeouts, idempotency key, and credential redaction.
 */
@Component
@ConditionalOnProperty(name = "jana.otp.mock-enabled", havingValue = "false", matchIfMissing = true)
public class SmsOtpAdapter implements OtpDeliveryAdapter {
    private final RestClient client;
    private final String endpoint;
    private final String apiKey;
    private final String dltTemplateId;
    private final boolean enabled;

    public SmsOtpAdapter(
            String endpoint, String apiKey, String dltTemplateId, List<String> trustedHosts, int timeoutMs) {
        this(endpoint, apiKey, dltTemplateId, trustedHosts, timeoutMs, true);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public SmsOtpAdapter(
            @Value("${jana.otp.sms.endpoint:}") String endpoint,
            @Value("${jana.otp.sms.api-key:}") String apiKey,
            @Value("${jana.otp.sms.dlt-template-id:}") String dltTemplateId,
            @Value("${jana.otp.sms.trusted-hosts:}") List<String> trustedHosts,
            @Value("${jana.otp.sms.timeout-ms:3000}") int timeoutMs,
            @Value("${AUTH_SMS_OTP_ENABLED:false}") boolean enabled) {
        this.enabled = enabled;
        this.endpoint = endpoint == null ? "" : endpoint.strip();
        this.apiKey = apiKey == null ? "" : apiKey;
        this.dltTemplateId = dltTemplateId == null ? "" : dltTemplateId;
        if (this.enabled && !this.endpoint.isEmpty()) {
            validateEndpoint(this.endpoint, trustedHosts);
        }
        var rf = new SimpleClientHttpRequestFactory();
        rf.setConnectTimeout(Duration.ofMillis(timeoutMs));
        rf.setReadTimeout(Duration.ofMillis(timeoutMs));
        this.client = RestClient.builder().requestFactory(rf).build();
    }

    static void validateEndpoint(String url, List<String> trustedHosts) {
        URI uri = URI.create(url);
        if (!"https".equals(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null) {
            throw new IllegalStateException("Provider endpoint must use HTTPS without userinfo");
        }
        if (trustedHosts == null || !trustedHosts.contains(uri.getHost())) {
            throw new IllegalStateException("Untrusted provider host: " + uri.getHost());
        }
    }

    @Override
    public boolean supports(OtpChannel channel) {
        return enabled && channel == OtpChannel.SMS;
    }

    @Override
    public OtpDomain.OtpDeliveryResult deliver(OtpDomain.OtpDeliveryRequest request) {
        String mobile = Identifiers.mobile(request.normalizedDestination());
        if (endpoint.isEmpty() || apiKey.isBlank()) {
            return new OtpDomain.OtpDeliveryResult(request.requestId(), null,
                    OtpDomain.DeliveryStatus.FAILED, "SMS provider not configured");
        }
        Map<String, Object> payload = Map.of(
                "to", mobile,
                "templateId", dltTemplateId,
                "purpose", request.purpose().name(),
                "language", request.language().name(),
                "variables", List.of(request.otp(), Integer.toString(request.ttlMinutes()))
        );
        return postWithBoundedRetry(client, endpoint, apiKey, request.requestId(), payload, "SMS");
    }

    static OtpDomain.OtpDeliveryResult postWithBoundedRetry(
            RestClient client, String endpoint, String apiKey,
            java.util.UUID requestId, Map<String, Object> payload, String label) {
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                @SuppressWarnings("unchecked")
                Map<String, Object> body = client.post()
                        .uri(endpoint)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Authorization", "Bearer " + apiKey)
                        .header("Idempotency-Key", requestId.toString())
                        .body(payload)
                        .retrieve()
                        .body(Map.class);
                String msgId = body != null && body.get("messageId") != null
                        ? body.get("messageId").toString()
                        : label.toLowerCase() + "-" + requestId;
                return new OtpDomain.OtpDeliveryResult(requestId, msgId, OtpDomain.DeliveryStatus.SENT, null);
            } catch (HttpClientErrorException ex) {
                return new OtpDomain.OtpDeliveryResult(requestId, null,
                        OtpDomain.DeliveryStatus.REJECTED, label + " provider rejected request: " + ex.getStatusCode().value());
            } catch (HttpServerErrorException ex) {
                if (attempt == 1) {
                    return new OtpDomain.OtpDeliveryResult(requestId, null,
                            OtpDomain.DeliveryStatus.RETRYABLE_FAILURE, label + " provider server error: " + ex.getStatusCode().value());
                }
            } catch (ResourceAccessException ex) {
                // Do not blindly retry ambiguous I/O / read timeouts to avoid duplicate sends.
                return new OtpDomain.OtpDeliveryResult(requestId, null,
                        OtpDomain.DeliveryStatus.RETRYABLE_FAILURE, label + " provider timeout or network error");
            }
        }
        return new OtpDomain.OtpDeliveryResult(requestId, null,
                OtpDomain.DeliveryStatus.FAILED, label + " delivery failed");
    }
}
