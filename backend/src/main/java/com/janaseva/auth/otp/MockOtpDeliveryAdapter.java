package com.janaseva.auth.otp;

import jakarta.annotation.PostConstruct;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * Test/dev-only mock delivery adapter. Explicitly rejects activation in production.
 */
@Component
@ConditionalOnProperty(name = "jana.otp.mock-enabled", havingValue = "true")
public class MockOtpDeliveryAdapter implements OtpDeliveryAdapter {
    private final Environment env;
    private final List<OtpDomain.OtpDeliveryRequest> sent = new CopyOnWriteArrayList<>();

    public MockOtpDeliveryAdapter(Environment env) {
        this.env = env;
    }

    @PostConstruct
    void guardNonProd() {
        var profiles = Arrays.asList(env.getActiveProfiles());
        if (!profiles.contains("test") && !profiles.contains("dev")) {
            throw new IllegalStateException("MockOtpDeliveryAdapter cannot activate outside dev/test");
        }
    }

    @Override
    public boolean supports(OtpChannel channel) {
        return true;
    }

    @Override
    public OtpDomain.OtpDeliveryResult deliver(OtpDomain.OtpDeliveryRequest request) {
        sent.add(request);
        return new OtpDomain.OtpDeliveryResult(
                request.requestId(),
                "mock-" + request.channel().name().toLowerCase() + "-" + request.requestId(),
                OtpDomain.DeliveryStatus.SENT,
                null);
    }

    public List<OtpDomain.OtpDeliveryRequest> sent() { return List.copyOf(sent); }
    public void clear() { sent.clear(); }
}
