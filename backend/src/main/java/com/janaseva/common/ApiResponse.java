package com.janaseva.common;

import java.time.Instant;
import java.util.Objects;
import org.slf4j.MDC;

/**
 * Standard versioned API response envelope.
 */
public record ApiResponse<T>(
        boolean success,
        T data,
        ErrorDetail error,
        String correlationId,
        Instant timestamp) {

    public record ErrorDetail(String code, String message) {}

    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(true, data, null, correlation(), Instant.now());
    }

    public static <T> ApiResponse<T> fail(String code, String message) {
        return new ApiResponse<>(false, null, new ErrorDetail(code, message), correlation(), Instant.now());
    }

    private static String correlation() {
        return Objects.toString(MDC.get("correlation"), "");
    }
}
