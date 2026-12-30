package com.janaseva.auth.otp;

import com.janaseva.auth.identity.Identifiers;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * WhatsApp Business API authentication-template adapter.
 * Uses approved authentication templates only; never uses unofficial WhatsApp Web automation.
 */
@Component
@ConditionalOnProperty(name = "jana.otp.mock-enabled", havingValue = "false", matchIfMissing = true)
public class WhatsAppOtpAdapter implements OtpDeliveryAdapter {
    private final RestClient client;
    private final String endpoint;
    private final String accessToken;
    private final String templateName;
    private final boolean enabled;

    public WhatsAppOtpAdapter(
            String endpoint, String accessToken, String templateName, List<String> trustedHosts, int timeoutMs) {
        this(endpoint, accessToken, templateName, trustedHosts, timeoutMs, true);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public WhatsAppOtpAdapter(
            @Value("${jana.otp.whatsapp.endpoint:}") String endpoint,
            @Value("${jana.otp.whatsapp.access-token:}") String accessToken,
            @Value("${jana.otp.whatsapp.template-name:janaseva_auth_otp}") String templateName,
            @Value("${jana.otp.whatsapp.trusted-hosts:}") List<String> trustedHosts,
            @Value("${jana.otp.whatsapp.timeout-ms:3000}") int timeoutMs,
            @Value("${AUTH_WHATSAPP_OTP_ENABLED:false}") boolean enabled) {
        this.enabled = enabled;
        this.endpoint = endpoint == null ? "" : endpoint.strip();
        this.accessToken = accessToken == null ? "" : accessToken;
        this.templateName = templateName;
        if (this.enabled && !this.endpoint.isEmpty()) {
            SmsOtpAdapter.validateEndpoint(this.endpoint, trustedHosts);
        }
        var rf = new SimpleClientHttpRequestFactory();
        rf.setConnectTimeout(Duration.ofMillis(timeoutMs));
        rf.setReadTimeout(Duration.ofMillis(timeoutMs));
        this.client = RestClient.builder().requestFactory(rf).build();
    }

    @Override
    public boolean supports(OtpChannel channel) {
        return enabled && channel == OtpChannel.WHATSAPP;
    }

    @Override
    public OtpDomain.OtpDeliveryResult deliver(OtpDomain.OtpDeliveryRequest request) {
        String mobile = Identifiers.mobile(request.normalizedDestination());
        if (endpoint.isEmpty() || accessToken.isBlank()) {
            return new OtpDomain.OtpDeliveryResult(request.requestId(), null,
                    OtpDomain.DeliveryStatus.FAILED, "WhatsApp provider not configured");
        }
        Map<String, Object> payload = Map.of(
                "messaging_product", "whatsapp",
                "to", mobile,
                "type", "template",
                "template", Map.of(
                        "name", templateName,
                        "language", Map.of("code", request.language().name().toLowerCase()),
                        "category", "AUTHENTICATION",
                        "components", List.of(Map.of(
                                "type", "body",
                                "parameters", List.of(Map.of("type", "text", "text", request.otp()))
                        ))
                )
        );
        return SmsOtpAdapter.postWithBoundedRetry(client, endpoint, accessToken, request.requestId(), payload, "WhatsApp");
    }
}
