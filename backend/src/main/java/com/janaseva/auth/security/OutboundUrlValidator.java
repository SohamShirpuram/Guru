package com.janaseva.auth.security;

import com.janaseva.common.BusinessException;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.Set;
import org.springframework.http.HttpStatus;

/**
 * Phase 13: SSRF protection for outbound HTTP targets.
 */
public final class OutboundUrlValidator {
    private OutboundUrlValidator() {}

    public static URI validateHttpsPublic(String rawUrl, Set<String> allowedHosts) {
        if (rawUrl == null || rawUrl.isBlank()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_URL", "URL is required");
        }
        URI uri;
        try {
            uri = URI.create(rawUrl.strip());
        } catch (IllegalArgumentException ex) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_URL", "Malformed URL");
        }
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "SSRF_SCHEME_BLOCKED", "HTTPS without userinfo required");
        }
        String host = uri.getHost().toLowerCase();
        if (allowedHosts != null && !allowedHosts.isEmpty() && !allowedHosts.contains(host)) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "SSRF_HOST_NOT_ALLOWED", "Host not in allowlist");
        }
        try {
            for (InetAddress addr : InetAddress.getAllByName(host)) {
                if (addr.isAnyLocalAddress() || addr.isLoopbackAddress() || addr.isLinkLocalAddress()
                        || addr.isSiteLocalAddress() || addr.isMulticastAddress()) {
                    throw new BusinessException(HttpStatus.FORBIDDEN, "SSRF_PRIVATE_IP_BLOCKED",
                            "Private or loopback addresses are prohibited");
                }
            }
        } catch (UnknownHostException ex) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "SSRF_UNRESOLVABLE_HOST", "Host could not be resolved");
        }
        return uri;
    }
}
