package com.janaseva.auth.identity;

import jakarta.persistence.*;

@Entity
@Table(schema = "foundation", name = "user_role_assignments")
public class UserRoleAssignment extends IdentityRecord {
    protected UserRoleAssignment() {}

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", updatable = false)
    User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "role_id", updatable = false)
    Role role;

    @Enumerated(EnumType.STRING)
    @Column(name = "scope", nullable = false, updatable = false)
    Scope scope;

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "municipality_id", updatable = false)
    Municipality municipality;

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "officer_id", updatable = false)
    OfficerProfile officer;

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "assignment_id", updatable = false)
    OfficerAssignment assignment;
}
