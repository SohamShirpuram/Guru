package com.janaseva.auth.rbac;

import java.time.Instant;
import java.util.*;
import org.slf4j.MDC;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import static com.janaseva.auth.rbac.Decision.Reason.*;

@Component("access")
@EnableMethodSecurity
public class Access {
    private final PolicyStore store;
    private final ApplicationEventPublisher events;
    Access(PolicyStore store, ApplicationEventPublisher events) {
        this.store = store;
        this.events = events;
    }

    private Actor current() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.isAuthenticated() && auth.getPrincipal() instanceof Actor actor ? actor : null;
    }

    public UUID currentUserId() {
        Actor actor = current();
        if (actor == null) throw new AccessDeniedException("Unauthenticated");
        return actor.id();
    }

    public void gatewayDenial(boolean authenticationRequired) {
        record(current(),"HTTP_ACCESS","ROUTE",null,null,authenticationRequired ? UNTRUSTED : FORBIDDEN);
    }

    public boolean permit(Action action, UUID id) {
        return evaluate(action,id,null,1,0,false) != null;
    }

    public boolean directory() {
        return evaluate(Action.READ_SCOPE,null,"",1,0,true) != null;
    }

    PolicyStore.Match page(String prefix, int size, int offset) {
        var result = evaluate(Action.READ_SCOPE,null,prefix,size,offset,true);
        if (result == null) throw new AccessDeniedException("Denied");
        return result;
    }

    private PolicyStore.Match evaluate(Action action, UUID id, String prefix, int size, int offset, boolean listing) {
        Actor actor = current();
        var reason = UNTRUSTED;
        PolicyStore.Match match = null;
        if (actor != null && actor.kind()==Actor.Kind.HUMAN) {
            if (!"ACTIVE".equals(actor.status())) reason = INELIGIBLE;
            else if (action==null || (listing
                    ? prefix==null || !prefix.matches("[A-Z0-9_-]{0,64}") || size<1 || size>100 || offset<0
                    : (id==null)!=(action==Action.REVIEW_GLOBAL))) reason = INVALID;
            else {
                try {
                    match = store.human(actor,action,id,listing ? prefix : "",size,offset,listing);
                    reason = !match.eligible() ? INELIGIBLE : match.allowed() ? ALLOWED : FORBIDDEN;
                } catch (RuntimeException failure) {
                    reason = UNAVAILABLE;
                }
            }
        }
        String resource = action==Action.READ_SELF ? "USER" :
                action==Action.REVIEW_GLOBAL ? "GLOBAL" : listing ? "DIRECTORY" : "ASSIGNMENT";
        record(actor, action==null ? "UNKNOWN" : action.code,resource,id,match==null ? null : match.area(),reason);
        return reason==ALLOWED ? match : null;
    }

    boolean machine(Actor.Audience destination, String permission) {
        Actor actor = current();
        var reason = UNTRUSTED;
        boolean known = permission != null && MachineScopes.ALL.contains(permission);
        if (actor != null && actor.kind()==Actor.Kind.SERVICE) {
            if (!known || destination!=actor.audience() || !actor.authorities().contains(permission)
                    || !"ACTIVE".equals(actor.status())) reason = FORBIDDEN;
            else try {
                reason = store.machine(actor,permission) ? ALLOWED : FORBIDDEN;
            } catch (RuntimeException failure) {
                reason = UNAVAILABLE;
            }
        }
        record(actor,known ? permission : "UNKNOWN",destination==null ? "UNKNOWN" : destination.name(),
                actor==null ? null : actor.service(),null,reason);
        return reason==ALLOWED;
    }

    private void record(Actor actor, String permission, String type, UUID resource,
                        Decision.Jurisdiction area, Decision.Reason reason) {
        UUID correlation;
        try { correlation = UUID.fromString(Objects.toString(MDC.get("correlation"),"")); }
        catch (IllegalArgumentException invalid) { correlation = UUID.randomUUID(); }
        events.publishEvent(new Decision(actor==null ? null : actor.id(),actor==null ? null : actor.kind(),
                permission,type,resource,area,reason==ALLOWED,reason,Instant.now(),correlation));
    }
}
