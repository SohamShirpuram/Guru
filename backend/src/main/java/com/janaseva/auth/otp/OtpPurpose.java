package com.janaseva.auth.otp;

public enum OtpPurpose {
    REGISTRATION,
    PASSWORDLESS_LOGIN,
    EMAIL_VERIFICATION,
    MOBILE_VERIFICATION,
    PASSWORD_RESET,
    MFA_VERIFICATION,
    ACCOUNT_ACTIVATION,
    SENSITIVE_OPERATION_VERIFICATION;

    /** Contact verification never grants full session authentication. */
    public boolean isContactVerificationOnly() {
        return this == EMAIL_VERIFICATION || this == MOBILE_VERIFICATION;
    }

    /** Privileged MFA cannot be bypassed by basic login or contact verification purposes. */
    public boolean satisfiesMfa() {
        return this == MFA_VERIFICATION || this == SENSITIVE_OPERATION_VERIFICATION;
    }
}
