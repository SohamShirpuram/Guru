package com.janaseva.auth.otp;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

/**
 * Phase J: Gmail HTTPS API client using OAuth2 refresh-token exchange and RFC822 base64url encoding.
 */
@Component
public class GmailApiClient {
    private static final String TOKEN_URL = "https://oauth2.googleapis.com/token";
    private static final String SEND_URL = "https://gmail.googleapis.com/gmail/v1/users/me/messages/send";

    private final String clientId;
    private final String clientSecret;
    private final String refreshToken;
    private final String senderEmail;
    private final RestClient client;

    public GmailApiClient(
            @Value("${GMAIL_CLIENT_ID:}") String clientId,
            @Value("${GMAIL_CLIENT_SECRET:}") String clientSecret,
            @Value("${GMAIL_REFRESH_TOKEN:}") String refreshToken,
            @Value("${GMAIL_SENDER_EMAIL:}") String senderEmail) {
        this.clientId = clientId == null ? "" : clientId.strip();
        this.clientSecret = clientSecret == null ? "" : clientSecret.strip();
        this.refreshToken = refreshToken == null ? "" : refreshToken.strip();
        this.senderEmail = senderEmail == null ? "" : senderEmail.strip();
        var rf = new SimpleClientHttpRequestFactory();
        rf.setConnectTimeout(Duration.ofSeconds(3));
        rf.setReadTimeout(Duration.ofSeconds(5));
        this.client = RestClient.builder().requestFactory(rf).build();
    }

    public boolean isConfigured() {
        return !clientId.isEmpty() && !clientSecret.isEmpty() && !refreshToken.isEmpty() && !senderEmail.isEmpty();
    }

    public OtpDomain.OtpDeliveryResult sendEmail(UUID requestId, String to, String subject, String body) {
        if (!isConfigured()) {
            return new OtpDomain.OtpDeliveryResult(requestId, null,
                    OtpDomain.DeliveryStatus.FAILED, "Gmail API not configured");
        }
        OtpTemplates.rejectHeaderInjection(to);
        OtpTemplates.rejectHeaderInjection(subject);
        try {
            String accessToken = fetchAccessToken();
            String rawRfc822 = "From: " + senderEmail + "\r\n"
                    + "To: " + to + "\r\n"
                    + "Subject: " + subject + "\r\n"
                    + "MIME-Version: 1.0\r\n"
                    + "Content-Type: text/plain; charset=UTF-8\r\n\r\n"
                    + body;
            String encoded = Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(rawRfc822.getBytes(StandardCharsets.UTF_8));

            for (int attempt = 0; attempt < 2; attempt++) {
                try {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> resp = client.post()
                            .uri(SEND_URL)
                            .header("Authorization", "Bearer " + accessToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .body(Map.of("raw", encoded))
                            .retrieve()
                            .body(Map.class);
                    String msgId = resp != null && resp.get("id") != null
                            ? resp.get("id").toString()
                            : "gmail-" + requestId;
                    return new OtpDomain.OtpDeliveryResult(requestId, msgId, OtpDomain.DeliveryStatus.SENT, null);
                } catch (HttpServerErrorException ex) {
                    if (attempt == 1) {
                        return new OtpDomain.OtpDeliveryResult(requestId, null,
                                OtpDomain.DeliveryStatus.RETRYABLE_FAILURE, "Gmail server error: " + ex.getStatusCode().value());
                    }
                }
            }
            return new OtpDomain.OtpDeliveryResult(requestId, null, OtpDomain.DeliveryStatus.FAILED, "Gmail send failed");
        } catch (HttpClientErrorException ex) {
            return new OtpDomain.OtpDeliveryResult(requestId, null,
                    OtpDomain.DeliveryStatus.REJECTED, "Gmail client/auth error: " + ex.getStatusCode().value());
        } catch (ResourceAccessException ex) {
            return new OtpDomain.OtpDeliveryResult(requestId, null,
                    OtpDomain.DeliveryStatus.RETRYABLE_FAILURE, "Gmail API timeout or network error");
        }
    }

    private String fetchAccessToken() {
        var form = new LinkedMultiValueMap<String, String>();
        form.add("client_id", clientId);
        form.add("client_secret", clientSecret);
        form.add("refresh_token", refreshToken);
        form.add("grant_type", "refresh_token");
        @SuppressWarnings("unchecked")
        Map<String, Object> tokenResp = client.post()
                .uri(TOKEN_URL)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve()
                .body(Map.class);
        if (tokenResp == null || tokenResp.get("access_token") == null) {
            throw new IllegalStateException("Gmail OAuth token response missing access_token");
        }
        return tokenResp.get("access_token").toString();
    }

    RestClient restClient() { return client; }
}
