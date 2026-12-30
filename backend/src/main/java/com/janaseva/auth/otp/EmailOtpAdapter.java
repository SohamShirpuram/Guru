package com.janaseva.auth.otp;

import com.janaseva.auth.identity.Identifiers;
import jakarta.mail.internet.MimeMessage;
import java.nio.charset.StandardCharsets;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "jana.otp.mock-enabled", havingValue = "false", matchIfMissing = true)
public class EmailOtpAdapter implements OtpDeliveryAdapter {
    private final JavaMailSender mailSender;
    private final GmailApiClient gmailClient;
    private final String senderAddress;
    private final boolean tlsRequired;
    private final boolean enabled;

    public EmailOtpAdapter(
            ObjectProvider<JavaMailSender> mailSenderProvider,
            String senderAddress, String smtpHost, boolean startTls, boolean sslEnabled) {
        this(mailSenderProvider, null, senderAddress, smtpHost, startTls, sslEnabled, true);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public EmailOtpAdapter(
            ObjectProvider<JavaMailSender> mailSenderProvider,
            ObjectProvider<GmailApiClient> gmailProvider,
            @Value("${jana.otp.email.from:no-reply@janaseva.invalid}") String senderAddress,
            @Value("${spring.mail.host:localhost}") String smtpHost,
            @Value("${spring.mail.properties.mail.smtp.starttls.enable:false}") boolean startTls,
            @Value("${spring.mail.properties.mail.smtp.ssl.enable:false}") boolean sslEnabled,
            @Value("${AUTH_EMAIL_OTP_ENABLED:true}") boolean enabled) {
        this.mailSender = mailSenderProvider.getIfAvailable();
        this.gmailClient = gmailProvider == null ? null : gmailProvider.getIfAvailable();
        this.enabled = enabled;
        this.senderAddress = Identifiers.email(senderAddress);
        boolean local = "localhost".equalsIgnoreCase(smtpHost) || "127.0.0.1".equals(smtpHost);
        this.tlsRequired = !local;
        if (tlsRequired && !startTls && !sslEnabled && (gmailClient == null || !gmailClient.isConfigured())) {
            throw new IllegalStateException("External SMTP requires STARTTLS or SSL");
        }
    }

    @Override
    public boolean supports(OtpChannel channel) {
        return enabled && channel == OtpChannel.EMAIL;
    }

    @Override
    public OtpDomain.OtpDeliveryResult deliver(OtpDomain.OtpDeliveryRequest request) {
        OtpTemplates.rejectHeaderInjection(request.normalizedDestination());
        String to = Identifiers.email(request.normalizedDestination());
        String subject = OtpTemplates.subject(request.purpose(), request.language());
        String body = OtpTemplates.emailBody(request.purpose(), request.language(),
                request.otp(), request.ttlMinutes());
        if (gmailClient != null && gmailClient.isConfigured()) {
            return gmailClient.sendEmail(request.requestId(), to, subject, body);
        }
        if (mailSender == null) {
            return new OtpDomain.OtpDeliveryResult(request.requestId(), null,
                    OtpDomain.DeliveryStatus.FAILED, "Email transport not configured");
        }
        try {
            MimeMessage msg = mailSender.createMimeMessage();
            var helper = new MimeMessageHelper(msg, false, StandardCharsets.UTF_8.name());
            helper.setFrom(senderAddress);
            helper.setTo(to);
            helper.setSubject(subject);
            helper.setText(body, false);
            mailSender.send(msg);
            return new OtpDomain.OtpDeliveryResult(request.requestId(), "smtp-" + request.requestId(),
                    OtpDomain.DeliveryStatus.SENT, null);
        } catch (MailException ex) {
            return new OtpDomain.OtpDeliveryResult(request.requestId(), null,
                    OtpDomain.DeliveryStatus.RETRYABLE_FAILURE, "SMTP delivery failed");
        } catch (Exception ex) {
            return new OtpDomain.OtpDeliveryResult(request.requestId(), null,
                    OtpDomain.DeliveryStatus.FAILED, "Email construction failed");
        }
    }
}
