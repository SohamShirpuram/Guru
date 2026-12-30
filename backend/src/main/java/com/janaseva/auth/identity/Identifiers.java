package com.janaseva.auth.identity;

import java.util.Locale;
import java.util.regex.Pattern;

public final class Identifiers {
    private static final Pattern EMAIL = Pattern.compile(
        "[a-z0-9_%+-]+(\\.[a-z0-9_%+-]+)*@[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?"
        + "(\\.[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?)*\\.[a-z]{2,63}");

    private Identifiers() {}

    public static String email(String input) {
        String raw = input.strip();
        String normalized = raw.toLowerCase(Locale.ROOT);
        if (raw.length() > 254 || !raw.chars().allMatch(c -> c < 128)
                || normalized.indexOf('@') > 64 || !EMAIL.matcher(normalized).matches())
            throw new IllegalArgumentException("Invalid email");
        return normalized;
    }

    public static String mobile(String input) {
        String raw = input.strip();
        if (!raw.matches("\\+?[0-9]+([ -][0-9]+)*"))
            throw new IllegalArgumentException("Invalid mobile format");
        String value = raw.replace(" ", "").replace("-", "");
        if (value.matches("[6-9][0-9]{9}")) value = "+91" + value;
        if (!value.matches("\\+[1-9][0-9]{7,14}") ||
                (value.startsWith("+91") && !value.matches("\\+91[6-9][0-9]{9}")))
            throw new IllegalArgumentException("Invalid mobile");
        return value;
    }
}
