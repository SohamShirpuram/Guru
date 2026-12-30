package com.janaseva.auth.security;

import com.janaseva.common.BusinessException;
import com.janaseva.common.IdempotencyService;
import java.time.Duration;
import java.util.Arrays;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;

/**
 * Phase 9: Cloudflare Turnstile verification with action/hostname checks and Redis replay prevention.
 */
@Service
public class TurnstileService {
    private final boolean enabled;
    private final String secretKey;
    private final String siteVerifyUrl;
    private final String expectedHostname;
    private final boolean isProd;
    private final StringRedisTemplate redis;
    private RestClient client;

    public TurnstileService(
            Environment env,
            StringRedisTemplate redis,
            @Value("${TURNSTILE_ENABLED:false}") boolean enabled,
            @Value("${TURNSTILE_SECRET_KEY:}") String secretKey,
            @Value("${jana.turnstile.siteverify-url:https://challenges.cloudflare.com/turnstile/v0/siteverify}") String siteVerifyUrl,
            @Value("${jana.turnstile.expected-hostname:}") String expectedHostname) {
        this.enabled = enabled;
        this.secretKey = secretKey == null ? "" : secretKey.strip();
        this.siteVerifyUrl = siteVerifyUrl;
        this.expectedHostname = expectedHostname == null ? "" : expectedHostname.strip();
        this.redis = redis;
        var profiles = Arrays.asList(env.getActiveProfiles());
        this.isProd = !profiles.contains("test") && !profiles.contains("dev");
        if (this.enabled && this.isProd && (this.secretKey.isBlank() || this.secretKey.startsWith("1x00000000000000000000"))) {
            throw new IllegalStateException("Production Turnstile requires a valid non-dummy secret key");
        }
        var rf = new SimpleClientHttpRequestFactory();
        rf.setConnectTimeout(Duration.ofSeconds(3));
        rf.setReadTimeout(Duration.ofSeconds(3));
        this.client = RestClient.builder().requestFactory(rf).build();
    }

    public void verify(String token, String remoteIp, String expectedAction) {
        if (!enabled) return;
        if (token == null || token.isBlank() || token.length() > 2048) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "CAPTCHA_REQUIRED", "CAPTCHA token required");
        }
        if (isProd && token.startsWith("XXXX.DUMMY.TOKEN")) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "CAPTCHA_FAILED", "Dummy CAPTCHA token rejected in production");
        }
        String replayKey = "turnstile:used:" + IdempotencyService.sha256(token);
        try {
            if (Boolean.FALSE.equals(redis.opsForValue().setIfAbsent(replayKey, "1", Duration.ofMinutes(5)))) {
                throw new BusinessException(HttpStatus.FORBIDDEN, "CAPTCHA_REPLAYED", "CAPTCHA token already used");
            }
        } catch (BusinessException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE, "CAPTCHA_STORE_UNAVAILABLE", "CAPTCHA verification unavailable");
        }

        var form = new LinkedMultiValueMap<String, String>();
        form.add("secret", secretKey);
        form.add("response", token);
        if (remoteIp != null && !remoteIp.isBlank()) form.add("remoteip", remoteIp);

        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> resp = client.post()
                    .uri(siteVerifyUrl)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(Map.class);
            if (resp == null || !Boolean.TRUE.equals(resp.get("success"))) {
                throw new BusinessException(HttpStatus.FORBIDDEN, "CAPTCHA_FAILED", "CAPTCHA verification failed");
            }
            if (expectedAction != null && !expectedAction.isBlank() && !expectedAction.equals(resp.get("action"))) {
                throw new BusinessException(HttpStatus.FORBIDDEN, "CAPTCHA_ACTION_MISMATCH", "CAPTCHA action mismatch");
            }
            if (!expectedHostname.isBlank() && !expectedHostname.equals(resp.get("hostname"))) {
                throw new BusinessException(HttpStatus.FORBIDDEN, "CAPTCHA_HOST_MISMATCH", "CAPTCHA hostname mismatch");
            }
        } catch (BusinessException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE, "CAPTCHA_PROVIDER_UNAVAILABLE",
                    "CAPTCHA provider unreachable");
        }
    }

    void setClientForTest(RestClient client) { this.client = client; }
}
