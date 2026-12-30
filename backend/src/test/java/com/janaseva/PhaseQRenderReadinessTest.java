package com.janaseva;

import com.janaseva.auth.otp.GmailApiClient;
import com.janaseva.auth.otp.OtpChannel;
import com.janaseva.auth.otp.OtpDomain;
import com.janaseva.auth.otp.SmsOtpAdapter;
import com.janaseva.auth.otp.WhatsAppOtpAdapter;
import com.janaseva.common.BusinessException;
import com.janaseva.common.FeatureFlags;
import com.janaseva.document.SupabaseDocumentStorage;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class PhaseQRenderReadinessTest {

    @Test
    void upstashAndRenderEnvAcceptedInProdGuard() {
        var env = new MockEnvironment();
        env.setActiveProfiles("prod");
        env.setProperty("JANA_DB_PASSWORD", "dbpass");
        env.setProperty("JANA_PG_HOST", "dpg-123.singapore-postgres.render.com");
        env.setProperty("JANA_DATABASE", "janaseva");
        env.setProperty("SPRING_DATA_REDIS_HOST", "skilled-turtle-265354.upstash.io");
        env.setProperty("SPRING_DATA_REDIS_PASSWORD", "upstash-secret");
        env.setProperty("spring.datasource.url",
                "jdbc:postgresql://dpg-123.singapore-postgres.render.com:5432/janaseva?sslmode=verify-full&connectTimeout=4&socketTimeout=10");
        env.setProperty("spring.data.redis.ssl.enabled", "true");
        assertDoesNotThrow(() -> new EnvironmentGuard(env));
    }

    @Test
    void disabledProvidersDoNotRequireCredentialsOrSupportChannels() {
        var sms = new SmsOtpAdapter("", "", "", List.of(), 3000, false);
        assertFalse(sms.supports(OtpChannel.SMS));

        var wa = new WhatsAppOtpAdapter("", "", "tpl", List.of(), 3000, false);
        assertFalse(wa.supports(OtpChannel.WHATSAPP));

        var flags = new FeatureFlags();
        flags.setAiMode("MOCK");
        flags.setGuruAiEnabled(false);
        assertEquals("DISABLED", flags.getAiMode());
    }

    @Test
    void supabaseStorageRejectsInvalidUrlAndPathTraversal() {
        assertThrows(IllegalStateException.class,
                () -> new SupabaseDocumentStorage("http://insecure.supabase.co", "key", "GURU"));
        var storage = new SupabaseDocumentStorage("https://sjxopohlrmpyzasluqut.supabase.co", "secret-key", "GURU");
        assertTrue(storage.isConfigured());
        assertThrows(BusinessException.class,
                () -> storage.upload("../escape.pdf", "application/pdf", new byte[] {1}));
    }

    @Test
    void gmailHttpsApiRefreshesTokenAndSendsBase64UrlRfc822() throws Exception {
        var gmail = new GmailApiClient("cid", "csec", "rtok", "noreply@janaseva.in");
        assertTrue(gmail.isConfigured());
        var field = GmailApiClient.class.getDeclaredField("client");
        field.setAccessible(true);
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        field.set(gmail, builder.build());

        server.expect(requestTo("https://oauth2.googleapis.com/token"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"access_token\":\"tok-123\"}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://gmail.googleapis.com/gmail/v1/users/me/messages/send"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer tok-123"))
                .andRespond(withSuccess("{\"id\":\"gmail-msg-1\"}", MediaType.APPLICATION_JSON));

        var res = gmail.sendEmail(UUID.randomUUID(), "citizen@example.com", "Jana Seva OTP", "Code: 123456");
        assertEquals(OtpDomain.DeliveryStatus.SENT, res.status());
        assertEquals("gmail-msg-1", res.providerMessageId());
        server.verify();
    }
}
