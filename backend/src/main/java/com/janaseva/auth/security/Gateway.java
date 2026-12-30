package com.janaseva.auth.security;

import java.io.IOException;
import java.net.URI;
import java.util.List;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

@Configuration(proxyBeanMethods = false)
public class Gateway {
    @Bean
    SecurityFilterChain security(HttpSecurity http, com.janaseva.auth.rbac.Access access,
            com.janaseva.auth.rbac.SessionSecurity sessions,
            @Value("${JANA_ORIGINS:}") List<String> origins) throws Exception {
        var cors = new CorsConfiguration();
        for (String origin : origins) {
            var uri = URI.create(origin);
            if (!"https".equals(uri.getScheme()) || uri.getHost() == null ||
                    !origin.equals("https://" + uri.getRawAuthority()) || uri.getUserInfo() != null)
                throw new IllegalArgumentException("Expected exact HTTPS origin");
            cors.addAllowedOrigin(origin);
        }
        cors.setAllowCredentials(true);
        cors.setAllowedHeaders(List.of("Content-Type", "Authorization", "X-CSRF-TOKEN", "X-Correlation-ID"));
        cors.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        var source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", cors);
        return http.addFilterBefore(sessions.filter(),org.springframework.security.web.authentication.AnonymousAuthenticationFilter.class)
                .securityContext(c -> c.securityContextRepository(new org.springframework.security.web.context.RequestAttributeSecurityContextRepository()))
                .cors(c -> c.configurationSource(source))
                .headers(h -> h
                        .contentSecurityPolicy(c -> c.policyDirectives("default-src 'none'; frame-ancestors 'none'"))
                        .referrerPolicy(r -> r.policy(org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN))
                        .permissionsPolicyHeader(p -> p.policy("geolocation=(), microphone=(), camera=()")))
                .requestCache(c -> c.disable())
                .exceptionHandling(e -> e
                    .authenticationEntryPoint((q,r,x) -> {
                        access.gatewayDenial(true);
                        error(r, 401);
                    })
                    .accessDeniedHandler((q,r,x) -> {
                        access.gatewayDenial(false);
                        error(r, 403);
                    }))
                .authorizeHttpRequests(a -> a
                    .requestMatchers(HttpMethod.GET, "/actuator/health").permitAll()
                    .requestMatchers(HttpMethod.POST,
                            "/api/v1/auth/citizen/register",
                            "/api/v1/auth/citizen/verify-email",
                            "/api/v1/auth/citizen/login",
                            "/api/v1/auth/citizen/otp/request",
                            "/api/v1/auth/citizen/otp/login",
                            "/api/v1/auth/password/forgot",
                            "/api/v1/auth/password/reset",
                            "/api/v1/auth/guest/session",
                            "/api/v1/auth/privileged/login",
                            "/api/v1/auth/officer/activate",
                            "/api/v1/auth/mfa/totp/confirm-initial",
                            "/api/v1/auth/refresh",
                            "/api/v1/auth/machine/token").permitAll()
                    .requestMatchers(HttpMethod.GET,
                            "/api/v1/auth/oauth/google/url",
                            "/api/v1/auth/oauth/google/callback").permitAll()
                    .requestMatchers("/api/v1/**").authenticated()
                    .anyRequest().denyAll()).build();
    }

    public static String resolveClientIp(jakarta.servlet.http.HttpServletRequest req, java.util.Set<String> trustedProxies) {
        String remote = req.getRemoteAddr();
        if (trustedProxies != null && trustedProxies.contains(remote)) {
            String cf = req.getHeader("CF-Connecting-IP");
            if (cf != null && !cf.isBlank()) return cf.strip();
            String xff = req.getHeader("X-Forwarded-For");
            if (xff != null && !xff.isBlank()) return xff.split(",")[0].strip();
        }
        return remote;
    }

    public static void error(HttpServletResponse r, int status) throws IOException {
        r.setStatus(status);
        r.setContentType("application/json");
        r.getWriter().write("{\"status\":" + status + "}");
    }
}
