package com.janaseva.common;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Runtime feature flags controlling business API exposure, AI mode, and outbox processing.
 */
@Component
@ConfigurationProperties(prefix = "jana.features")
public class FeatureFlags {
    private boolean businessApiEnabled = false;
    private String aiMode = "DISABLED";
    private boolean guruAiEnabled = false;
    private boolean authEmailOtpEnabled = true;
    private boolean authGoogleEnabled = true;
    private boolean authSmsOtpEnabled = false;
    private boolean authWhatsappOtpEnabled = false;
    private boolean authWebauthnEnabled = false;
    private boolean outboxEnabled = true;
    private boolean notificationsMockEnabled = false;

    public boolean isBusinessApiEnabled() { return businessApiEnabled; }
    public void setBusinessApiEnabled(boolean businessApiEnabled) { this.businessApiEnabled = businessApiEnabled; }

    public String getAiMode() { return guruAiEnabled ? aiMode : "DISABLED"; }
    public String getRawAiMode() { return aiMode; }
    public void setAiMode(String aiMode) {
        if (aiMode == null || (!aiMode.equals("MOCK") && !aiMode.equals("LIVE") && !aiMode.equals("DISABLED"))) {
            throw new IllegalArgumentException("Invalid jana.features.ai-mode: " + aiMode);
        }
        this.aiMode = aiMode;
    }

    public boolean isGuruAiEnabled() { return guruAiEnabled; }
    public void setGuruAiEnabled(boolean guruAiEnabled) { this.guruAiEnabled = guruAiEnabled; }

    public boolean isAuthEmailOtpEnabled() { return authEmailOtpEnabled; }
    public void setAuthEmailOtpEnabled(boolean authEmailOtpEnabled) { this.authEmailOtpEnabled = authEmailOtpEnabled; }

    public boolean isAuthGoogleEnabled() { return authGoogleEnabled; }
    public void setAuthGoogleEnabled(boolean authGoogleEnabled) { this.authGoogleEnabled = authGoogleEnabled; }

    public boolean isAuthSmsOtpEnabled() { return authSmsOtpEnabled; }
    public void setAuthSmsOtpEnabled(boolean authSmsOtpEnabled) { this.authSmsOtpEnabled = authSmsOtpEnabled; }

    public boolean isAuthWhatsappOtpEnabled() { return authWhatsappOtpEnabled; }
    public void setAuthWhatsappOtpEnabled(boolean authWhatsappOtpEnabled) { this.authWhatsappOtpEnabled = authWhatsappOtpEnabled; }

    public boolean isAuthWebauthnEnabled() { return authWebauthnEnabled; }
    public void setAuthWebauthnEnabled(boolean authWebauthnEnabled) { this.authWebauthnEnabled = authWebauthnEnabled; }

    public boolean isOutboxEnabled() { return outboxEnabled; }
    public void setOutboxEnabled(boolean outboxEnabled) { this.outboxEnabled = outboxEnabled; }

    public boolean isNotificationsMockEnabled() { return notificationsMockEnabled; }
    public void setNotificationsMockEnabled(boolean notificationsMockEnabled) {
        this.notificationsMockEnabled = notificationsMockEnabled;
    }
}
