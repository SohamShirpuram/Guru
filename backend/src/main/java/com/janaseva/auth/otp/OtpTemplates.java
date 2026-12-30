package com.janaseva.auth.otp;

/**
 * Safe multilingual (EN, MR, HI) OTP message templates with header-injection rejection.
 */
public final class OtpTemplates {
    private OtpTemplates() {}

    public static void rejectHeaderInjection(String value) {
        if (value == null || value.indexOf('\r') >= 0 || value.indexOf('\n') >= 0
                || value.toLowerCase().contains("%0a") || value.toLowerCase().contains("%0d")) {
            throw new IllegalArgumentException("Header injection characters rejected");
        }
    }

    public static String subject(OtpPurpose purpose, OtpLanguage lang) {
        String action = purposeLabel(purpose, lang);
        return switch (lang) {
            case EN -> "Jana Seva verification code: " + action;
            case MR -> "जनसेवा पडताळणी कोड: " + action;
            case HI -> "जनसेवा सत्यापन कोड: " + action;
        };
    }

    public static String emailBody(OtpPurpose purpose, OtpLanguage lang, String otp, int ttlMinutes) {
        String action = purposeLabel(purpose, lang);
        return switch (lang) {
            case EN -> "Your Jana Seva verification code for " + action + " is: " + otp
                    + "\n\nThis code expires in " + ttlMinutes + " minutes. Do not share it with anyone.";
            case MR -> action + " साठी तुमचा जनसेवा पडताळणी कोड आहे: " + otp
                    + "\n\nहा कोड " + ttlMinutes + " मिनिटांत कालबाह्य होईल. हा कोड कोणाशीही शेअर करू नका.";
            case HI -> action + " के लिए आपका जनसेवा सत्यापन कोड है: " + otp
                    + "\n\nयह कोड " + ttlMinutes + " मिनट में समाप्त हो जाएगा। इसे किसी के साथ साझा न करें।";
        };
    }

    public static String purposeLabel(OtpPurpose purpose, OtpLanguage lang) {
        return switch (lang) {
            case EN -> switch (purpose) {
                case REGISTRATION -> "account registration";
                case PASSWORDLESS_LOGIN -> "sign in";
                case EMAIL_VERIFICATION -> "email verification";
                case MOBILE_VERIFICATION -> "mobile verification";
                case PASSWORD_RESET -> "password recovery";
                case MFA_VERIFICATION -> "multi-factor verification";
                case ACCOUNT_ACTIVATION -> "account activation";
                case SENSITIVE_OPERATION_VERIFICATION -> "sensitive operation approval";
            };
            case MR -> switch (purpose) {
                case REGISTRATION -> "खाते नोंदणी";
                case PASSWORDLESS_LOGIN -> "लॉगिन";
                case EMAIL_VERIFICATION -> "ईमेल पडताळणी";
                case MOBILE_VERIFICATION -> "मोबाईल पडताळणी";
                case PASSWORD_RESET -> "पासवर्ड पुनर्प्राप्ती";
                case MFA_VERIFICATION -> "बहु-घटक पडताळणी";
                case ACCOUNT_ACTIVATION -> "खाते सक्रियकरण";
                case SENSITIVE_OPERATION_VERIFICATION -> "संवेदनशील कृती मंजुरी";
            };
            case HI -> switch (purpose) {
                case REGISTRATION -> "खाता पंजीकरण";
                case PASSWORDLESS_LOGIN -> "साइन इन";
                case EMAIL_VERIFICATION -> "ईमेल सत्यापन";
                case MOBILE_VERIFICATION -> "मोबाइल सत्यापन";
                case PASSWORD_RESET -> "पासवर्ड पुनर्प्राप्ति";
                case MFA_VERIFICATION -> "बहु-कारक सत्यापन";
                case ACCOUNT_ACTIVATION -> "खाता सक्रियण";
                case SENSITIVE_OPERATION_VERIFICATION -> "संवेदनशील कार्य अनुमोदन";
            };
        };
    }
}
