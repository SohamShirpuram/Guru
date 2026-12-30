package com.janaseva;

import com.janaseva.auth.security.Gateway;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import jakarta.validation.ConstraintViolationException;

@RestControllerAdvice
class Errors {
    @ExceptionHandler({MethodArgumentNotValidException.class, ConstraintViolationException.class,
            HttpMessageNotReadableException.class, org.springframework.web.method.annotation.HandlerMethodValidationException.class,
            org.springframework.web.bind.MissingServletRequestParameterException.class})
    void invalid(HttpServletResponse response) throws IOException {
        Gateway.error(response, 400);
    }

    @ExceptionHandler(org.springframework.web.HttpMediaTypeNotSupportedException.class)
    void unsupportedMedia(HttpServletResponse response) throws IOException {
        Gateway.error(response, 415);
    }

    @ExceptionHandler(org.springframework.web.HttpRequestMethodNotSupportedException.class)
    void methodNotAllowed(HttpServletResponse response) throws IOException {
        Gateway.error(response, 405);
    }

    @ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
    void payloadTooLarge(HttpServletResponse response) throws IOException {
        Gateway.error(response, 413);
    }

    @ExceptionHandler(org.springframework.security.access.AccessDeniedException.class)
    void denied(HttpServletResponse response) throws IOException {
        var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        Gateway.error(response, auth == null || !auth.isAuthenticated() ||
                auth instanceof org.springframework.security.authentication.AnonymousAuthenticationToken ? 401 : 403);
    }

    @ExceptionHandler(com.janaseva.common.BusinessException.class)
    void business(com.janaseva.common.BusinessException ex, HttpServletResponse response) throws IOException {
        response.setStatus(ex.status().value());
        response.setContentType("application/json");
        String safeMsg = ex.getMessage() == null ? "" : ex.getMessage().replace("\"", "'");
        response.getWriter().write("{\"status\":" + ex.status().value() + ",\"code\":\"" + ex.code() + "\",\"message\":\"" + safeMsg + "\"}");
    }

    @ExceptionHandler(Exception.class)
    void failure(HttpServletResponse response) throws IOException {
        Gateway.error(response, 500);
    }
}
