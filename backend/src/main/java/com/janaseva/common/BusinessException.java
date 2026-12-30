package com.janaseva.common;

import org.springframework.http.HttpStatus;

/**
 * Domain exception carrying an HTTP status, stable machine code, and sanitized client message.
 */
public class BusinessException extends RuntimeException {
    private final HttpStatus status;
    private final String code;

    public BusinessException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public HttpStatus status() { return status; }
    public String code() { return code; }
}
