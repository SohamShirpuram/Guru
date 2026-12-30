package com.janaseva.auth.otp;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.ExpectedCount.times;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class OtpUnitTest {

    @Test
    void policyBoundsAndPurposeIsolation() {
        var policy = new OtpPolicy();
        assertEquals(6, policy.getDigits());
        assertEquals(300, policy.getTtlSeconds());
        assertThrows(IllegalArgumentException.class, () -> policy.setDigits(4));
        assertThrows(IllegalArgumentException.class, () -> policy.setTtlSeconds(1));
        assertThrows(IllegalArgumentException.class, () -> policy.setMaxAttempts(20));
        assertThrows(IllegalArgumentException.class, () -> policy.setResendCooldownSeconds(500));
        assertThrows(IllegalArgumentException.class, () -> policy.setMaxSendsPerHour(100));

        assertTrue(OtpPurpose.EMAIL_VERIFICATION.isContactVerificationOnly());
        assertTrue(OtpPurpose.MOBILE_VERIFICATION.isContactVerificationOnly());
        assertFalse(OtpPurpose.PASSWORDLESS_LOGIN.isContactVerificationOnly());
        assertFalse(OtpPurpose.PASSWORDLESS_LOGIN.satisfiesMfa());
        assertTrue(OtpPurpose.MFA_VERIFICATION.satisfiesMfa());
    }

    @Test
    void cryptoGenerationHmacMaskingAndProxy() {
        var prodEnv = new MockEnvironment();
        prodEnv.setActiveProfiles("prod");
        var policy = new OtpPolicy();
        assertThrows(IllegalStateException.class, () -> new OtpCrypto(prodEnv, policy));

        policy.setMockEnabled(true);
        prodEnv.setProperty("JANA_OTP_HMAC_SECRET", "s".repeat(32));
        assertThrows(IllegalStateException.class, () -> new OtpCrypto(prodEnv, policy));

        policy.setMockEnabled(false);
        var crypto = new OtpCrypto(prodEnv, policy);
        for (int i = 0; i < 50; i++) {
            String otp = crypto.generateSixDigitOtp();
            assertTrue(otp.matches("[0-9]{6}"));
        }

        UUID cid = UUID.randomUUID();
        String d1 = crypto.digest(cid, OtpPurpose.PASSWORDLESS_LOGIN, OtpChannel.SMS, "+919876543210", "000042");
        String d2 = crypto.digest(cid, OtpPurpose.PASSWORD_RESET, OtpChannel.SMS, "+919876543210", "000042");
        String d3 = crypto.digest(cid, OtpPurpose.PASSWORDLESS_LOGIN, OtpChannel.WHATSAPP, "+919876543210", "000042");
        assertNotEquals(d1, d2);
        assertNotEquals(d1, d3);
        assertTrue(OtpCrypto.constantTimeEquals(d1, d1));
        assertFalse(OtpCrypto.constantTimeEquals(d1, d2));

        assertEquals("+919876543210", OtpCrypto.normalizeDestination(OtpChannel.SMS, "98765 43210"));
        assertEquals("+447700900123", OtpCrypto.normalizeDestination(OtpChannel.WHATSAPP, "+44 7700 900123"));
        assertEquals("citizen@example.org", OtpCrypto.normalizeDestination(OtpChannel.EMAIL, " Citizen@Example.org "));
        assertThrows(IllegalArgumentException.class, () -> OtpCrypto.normalizeDestination(OtpChannel.SMS, "12345"));
        assertThrows(IllegalArgumentException.class, () -> OtpCrypto.normalizeDestination(OtpChannel.EMAIL, "bad@email"));

        assertEquals("c***@example.org", OtpCrypto.maskDestination(OtpChannel.EMAIL, "citizen@example.org"));
        assertTrue(OtpCrypto.maskDestination(OtpChannel.SMS, "+919876543210").endsWith("3210"));

        // Spoofed X-Forwarded-For ignored when remoteIp is not a trusted proxy
        assertEquals("198.51.100.10", OtpCrypto.resolveClientIp("198.51.100.10", "203.0.113.5", List.of("10.0.0.1")));
        assertEquals("203.0.113.5", OtpCrypto.resolveClientIp("10.0.0.1", "203.0.113.5, 10.0.0.1", List.of("10.0.0.1")));
    }

    @Test
    void templatesAndEmailAdapter() {
        for (OtpLanguage lang : OtpLanguage.values()) {
            assertFalse(OtpTemplates.subject(OtpPurpose.REGISTRATION, lang).isBlank());
            String body = OtpTemplates.emailBody(OtpPurpose.PASSWORD_RESET, lang, "007123", 5);
            assertTrue(body.contains("007123") && body.contains("5"));
        }
        assertThrows(IllegalArgumentException.class, () -> OtpTemplates.rejectHeaderInjection("a@b.com\r\nBcc: evil@x.com"));
        assertThrows(IllegalArgumentException.class, () -> OtpTemplates.rejectHeaderInjection("a@b.com%0a"));

        var sender = Mockito.mock(JavaMailSender.class);
        Mockito.when(sender.createMimeMessage()).thenReturn(new MimeMessage((Session) null));
        var provider = new org.springframework.beans.factory.ObjectProvider<JavaMailSender>() {
            @Override public JavaMailSender getObject() { return sender; }
            @Override public JavaMailSender getIfAvailable() { return sender; }
            @Override public JavaMailSender getIfUnique() { return sender; }
        };

        assertThrows(IllegalStateException.class, () ->
                new EmailOtpAdapter(provider, "noreply@janaseva.invalid", "smtp.external.example", false, false));

        var adapter = new EmailOtpAdapter(provider, "noreply@janaseva.invalid", "localhost", false, false);
        var req = new OtpDomain.OtpDeliveryRequest(UUID.randomUUID(), UUID.randomUUID(),
                "user@example.org", OtpChannel.EMAIL, OtpPurpose.EMAIL_VERIFICATION, OtpLanguage.MR, "012345", 5);
        var res = adapter.deliver(req);
        assertEquals(OtpDomain.DeliveryStatus.SENT, res.status());
        Mockito.verify(sender).send(Mockito.any(MimeMessage.class));

        Mockito.doThrow(new MailSendException("smtp down")).when(sender).send(Mockito.any(MimeMessage.class));
        var failRes = adapter.deliver(req);
        assertEquals(OtpDomain.DeliveryStatus.RETRYABLE_FAILURE, failRes.status());
    }

    @Test
    void smsAndWhatsAppAdapters() {
        assertThrows(IllegalStateException.class, () ->
                new SmsOtpAdapter("http://sms.example/send", "key", "tpl", List.of("sms.example"), 1000));
        assertThrows(IllegalStateException.class, () ->
                new SmsOtpAdapter("https://evil.example/send", "key", "tpl", List.of("sms.example"), 1000));

        var sms = new SmsOtpAdapter("https://sms.example/v1/send", "secret-sms-key", "DLT_123", List.of("sms.example"), 1000);
        var builder = RestClient.builder();
        var server = MockRestServiceServer.bindTo(builder).build();
        ReflectionTestUtils.setField(sms, "client", builder.build());

        var smsReq = new OtpDomain.OtpDeliveryRequest(UUID.randomUUID(), UUID.randomUUID(),
                "+919876543210", OtpChannel.SMS, OtpPurpose.MOBILE_VERIFICATION, OtpLanguage.EN, "004321", 5);
        server.expect(times(1), requestTo("https://sms.example/v1/send"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer secret-sms-key"))
                .andExpect(header("Idempotency-Key", smsReq.requestId().toString()))
                .andRespond(withSuccess("{\"messageId\":\"sms-99\"}", MediaType.APPLICATION_JSON));

        var smsOk = sms.deliver(smsReq);
        assertEquals(OtpDomain.DeliveryStatus.SENT, smsOk.status());
        assertEquals("sms-99", smsOk.providerMessageId());
        server.verify();

        // 400 Rejected (no retry)
        server.reset();
        server.expect(times(1), requestTo("https://sms.example/v1/send"))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST));
        var sms400 = sms.deliver(smsReq);
        assertEquals(OtpDomain.DeliveryStatus.REJECTED, sms400.status());
        server.verify();

        // 500 -> 1 retry -> 200
        server.reset();
        server.expect(times(1), requestTo("https://sms.example/v1/send"))
                .andRespond(withServerError());
        server.expect(times(1), requestTo("https://sms.example/v1/send"))
                .andRespond(withSuccess("{\"messageId\":\"sms-retry\"}", MediaType.APPLICATION_JSON));
        var smsRetry = sms.deliver(smsReq);
        assertEquals(OtpDomain.DeliveryStatus.SENT, smsRetry.status());
        assertEquals("sms-retry", smsRetry.providerMessageId());
        server.verify();

        // WhatsApp Business authentication template
        var wa = new WhatsAppOtpAdapter("https://graph.whatsapp.example/messages", "secret-wa-token",
                "janaseva_auth_otp", List.of("graph.whatsapp.example"), 1000);
        var waBuilder = RestClient.builder();
        var waServer = MockRestServiceServer.bindTo(waBuilder).build();
        ReflectionTestUtils.setField(wa, "client", waBuilder.build());

        waServer.expect(times(1), requestTo("https://graph.whatsapp.example/messages"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("AUTHENTICATION")))
                .andRespond(withSuccess("{\"messageId\":\"wa-1\"}", MediaType.APPLICATION_JSON));

        var waReq = new OtpDomain.OtpDeliveryRequest(UUID.randomUUID(), UUID.randomUUID(),
                "+919876543210", OtpChannel.WHATSAPP, OtpPurpose.PASSWORDLESS_LOGIN, OtpLanguage.HI, "123456", 5);
        var waRes = wa.deliver(waReq);
        assertEquals(OtpDomain.DeliveryStatus.SENT, waRes.status());
        assertFalse(waRes.toString().contains("secret-wa-token"));
        waServer.verify();

        // Mock adapter rejects prod
        var prodEnv = new MockEnvironment();
        prodEnv.setActiveProfiles("prod");
        var mock = new MockOtpDeliveryAdapter(prodEnv);
        assertThrows(IllegalStateException.class, mock::guardNonProd);
    }
}
