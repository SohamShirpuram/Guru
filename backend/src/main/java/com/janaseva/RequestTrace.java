package com.janaseva;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.UUID;
import org.slf4j.*;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
class RequestTrace extends OncePerRequestFilter {
    private static final Logger log = LoggerFactory.getLogger(RequestTrace.class);
    static final String HEADER = "X-Correlation-ID";

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        String id = req.getHeader(HEADER);
        if (id == null || !id.matches("[a-fA-F0-9]{8}(-[a-fA-F0-9]{4}){3}-[a-fA-F0-9]{12}"))
            id = UUID.randomUUID().toString();
        res.setHeader(HEADER, id);
        try (var trace = MDC.putCloseable("correlation", id)) {
            try {
                chain.doFilter(req, res);
            } finally {
                MDC.put("status", Integer.toString(res.getStatus()));
                try { log.info("request"); } finally { MDC.remove("status"); }
            }
        }
    }
}
