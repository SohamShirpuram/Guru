package com.janaseva.auth.rbac;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;

// Internal authentication snapshot. Only live database bindings can grant a human permission.
record Actor(UUID id, Kind kind, String status, long credentialVersion, Assurance assurance,
             UUID session, UUID service, Audience audience, Set<String> authorities, Set<Binding> roles) {
    enum Kind { HUMAN, GUEST, SERVICE }
    enum Assurance { BASIC, MFA, MACHINE }
    enum Audience { GURU_API, JANA_CALLBACK }
    record Binding(String role, UUID municipality, UUID department, UUID section, UUID ward) {}

    Actor {
        Objects.requireNonNull(id);
        Objects.requireNonNull(kind);
        Objects.requireNonNull(assurance);
        Objects.requireNonNull(status);
        authorities = Set.copyOf(authorities);
        roles = Set.copyOf(roles);
        boolean machine = kind == Kind.SERVICE;
        if (credentialVersion < 0 || machine != (assurance == Assurance.MACHINE)
                || machine != (audience != null) || machine != (service != null)
                || machine && (!id.equals(service) || session != null || !roles.isEmpty())
                || kind == Kind.GUEST && (!roles.isEmpty() || assurance != Assurance.BASIC))
            throw new IllegalArgumentException("Inconsistent identity context");
    }

    @Override public String toString() { return kind.name(); }
}
