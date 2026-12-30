package com.janaseva.common;

/**
 * Supported platform languages: English (EN), Marathi (MR), and Hindi (HI).
 */
public enum AppLanguage {
    EN, MR, HI;

    public static AppLanguage fromHeader(String acceptLanguage) {
        if (acceptLanguage == null || acceptLanguage.isBlank()) return EN;
        String lower = acceptLanguage.toLowerCase();
        if (lower.startsWith("mr")) return MR;
        if (lower.startsWith("hi")) return HI;
        return EN;
    }
}
