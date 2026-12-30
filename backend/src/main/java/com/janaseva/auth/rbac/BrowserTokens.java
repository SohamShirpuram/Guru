package com.janaseva.auth.rbac;

import java.time.Duration;
import org.springframework.http.*;

final class BrowserTokens {
    private BrowserTokens() {}
    static final String PATH="/api/v1/auth";
    static HttpHeaders headers(HumanSessions.Pair pair) {
        var headers = new HttpHeaders();
        headers.setCacheControl("no-store");
        var cookie=ResponseCookie.from("__Secure-jana-refresh",pair==null ? "" : pair.refresh)
                .secure(true).httpOnly(true).path(PATH).sameSite("Strict");
        if (pair==null) cookie.maxAge(Duration.ZERO);
        else if (pair.remember) cookie.maxAge(Duration.ofDays(30));
        headers.add(HttpHeaders.SET_COOKIE,cookie.build().toString());
        return headers;
    }
}
