package com.janaseva.auth.otp;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Centrally configurable OTP security limits with strict safe-bounds validation.
 */
@Component
@ConfigurationProperties(prefix = "jana.otp")
public class OtpPolicy {
    private int digits = 6;
    private int ttlSeconds = 300;
    private int maxAttempts = 5;
    private int resendCooldownSeconds = 60;
    private int maxSendsPerHour = 5;
    private int maxVerifyPerHour = 15;
    private int receiptTtlSeconds = 120;
    private int globalChannelBudgetPerHour = 10_000;
    private List<String> trustedProxies = List.of();
    private boolean mockEnabled = false;

    public int getDigits() { return digits; }
    public void setDigits(int digits) {
        if (digits != 6) throw new IllegalArgumentException("OTP length must be 6 digits");
        this.digits = digits;
    }

    public int getTtlSeconds() { return ttlSeconds; }
    public void setTtlSeconds(int ttlSeconds) {
        if (ttlSeconds < 5 || ttlSeconds > 600)
            throw new IllegalArgumentException("OTP TTL must be between 5 and 600 seconds");
        this.ttlSeconds = ttlSeconds;
    }

    public int getMaxAttempts() { return maxAttempts; }
    public void setMaxAttempts(int maxAttempts) {
        if (maxAttempts < 1 || maxAttempts > 10)
            throw new IllegalArgumentException("Max attempts must be between 1 and 10");
        this.maxAttempts = maxAttempts;
    }

    public int getResendCooldownSeconds() { return resendCooldownSeconds; }
    public void setResendCooldownSeconds(int resendCooldownSeconds) {
        if (resendCooldownSeconds < 1 || resendCooldownSeconds > 300)
            throw new IllegalArgumentException("Resend cooldown must be between 1 and 300 seconds");
        this.resendCooldownSeconds = resendCooldownSeconds;
    }

    public int getMaxSendsPerHour() { return maxSendsPerHour; }
    public void setMaxSendsPerHour(int maxSendsPerHour) {
        if (maxSendsPerHour < 1 || maxSendsPerHour > 20)
            throw new IllegalArgumentException("Max sends per hour must be between 1 and 20");
        this.maxSendsPerHour = maxSendsPerHour;
    }

    public int getMaxVerifyPerHour() { return maxVerifyPerHour; }
    public void setMaxVerifyPerHour(int maxVerifyPerHour) {
        if (maxVerifyPerHour < 3 || maxVerifyPerHour > 50)
            throw new IllegalArgumentException("Max verify per hour must be between 3 and 50");
        this.maxVerifyPerHour = maxVerifyPerHour;
    }

    public int getReceiptTtlSeconds() { return receiptTtlSeconds; }
    public void setReceiptTtlSeconds(int receiptTtlSeconds) {
        if (receiptTtlSeconds < 5 || receiptTtlSeconds > 300)
            throw new IllegalArgumentException("Receipt TTL must be between 5 and 300 seconds");
        this.receiptTtlSeconds = receiptTtlSeconds;
    }

    public int getGlobalChannelBudgetPerHour() { return globalChannelBudgetPerHour; }
    public void setGlobalChannelBudgetPerHour(int globalChannelBudgetPerHour) {
        if (globalChannelBudgetPerHour < 10 || globalChannelBudgetPerHour > 1_000_000)
            throw new IllegalArgumentException("Global channel budget out of bounds");
        this.globalChannelBudgetPerHour = globalChannelBudgetPerHour;
    }

    public List<String> getTrustedProxies() { return trustedProxies; }
    public void setTrustedProxies(List<String> trustedProxies) {
        this.trustedProxies = trustedProxies == null ? List.of() : List.copyOf(trustedProxies);
    }

    public boolean isMockEnabled() { return mockEnabled; }
    public void setMockEnabled(boolean mockEnabled) { this.mockEnabled = mockEnabled; }
}
