package com.janaseva.auth.rbac;

import org.springframework.stereotype.Component;

@Component
public class SessionSecurity {
    private final HumanSessions sessions;
    SessionSecurity(HumanSessions sessions) { this.sessions=sessions; }
    public HumanBearer filter() { return new HumanBearer(sessions); }
}
