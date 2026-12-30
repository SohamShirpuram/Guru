package com.janaseva.auth.rbac;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import com.janaseva.auth.security.Gateway;

// Constructed only inside the security chain, never servlet-auto-registered.
public final class HumanBearer extends OncePerRequestFilter {
    private final HumanSessions sessions;
    HumanBearer(HumanSessions sessions) { this.sessions=sessions; }

    @Override protected void doFilterInternal(HttpServletRequest req,HttpServletResponse res,FilterChain chain)
            throws IOException,ServletException {
        String header=req.getHeader("Authorization");
        if (header==null || !header.regionMatches(true,0,"Bearer ",0,7)) {
            chain.doFilter(req,res);
            return;
        }
        Actor actor;
        try { actor=sessions.authenticate(header.substring(7)); }
        catch (RuntimeException unavailable) { actor=null; }
        if (actor==null) {
            SecurityContextHolder.clearContext();
            Gateway.error(res,401);
            return;
        }
        var context=SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(actor,null,java.util.List.of()));
        SecurityContextHolder.setContext(context);
        try { chain.doFilter(req,res); }
        finally { SecurityContextHolder.clearContext(); }
    }
}
