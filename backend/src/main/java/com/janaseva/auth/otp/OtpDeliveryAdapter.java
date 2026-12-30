package com.janaseva.auth.otp;

public interface OtpDeliveryAdapter {
    boolean supports(OtpChannel channel);
    OtpDomain.OtpDeliveryResult deliver(OtpDomain.OtpDeliveryRequest request);
}
