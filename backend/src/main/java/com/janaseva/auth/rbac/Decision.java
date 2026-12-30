package com.janaseva.auth.rbac;

import java.time.Instant;
import java.util.UUID;

record Decision(UUID actor, Actor.Kind kind, String permission, String resourceType,
                UUID resource, Jurisdiction jurisdiction, boolean allowed, Reason reason,
                Instant timestamp, UUID correlation) {
    enum Reason { ALLOWED, UNTRUSTED, INELIGIBLE, FORBIDDEN, INVALID, UNAVAILABLE }
    record Jurisdiction(UUID municipality, UUID department, UUID section, UUID ward) {}
}
