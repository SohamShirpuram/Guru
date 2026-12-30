package com.janaseva.auth.identity;

import jakarta.persistence.*;

@Entity
@Table(schema = "foundation", name = "roles")
public class Role extends IdentityRecord {
    protected Role() {}

    @Enumerated(EnumType.STRING)
    @Column(name = "code", nullable = false, updatable = false)
    RoleCode code;

    @Enumerated(EnumType.STRING)
    @Column(name = "scope", nullable = false, updatable = false)
    Scope scope;
}
