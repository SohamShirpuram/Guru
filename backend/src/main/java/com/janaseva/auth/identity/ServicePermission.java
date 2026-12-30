package com.janaseva.auth.identity;

import jakarta.persistence.*;

@Entity
@Table(schema = "foundation", name = "service_permissions")
public class ServicePermission extends IdentityRecord {
    protected ServicePermission() {}

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "service_id", updatable = false)
    ServiceAccount service;

    @Enumerated(EnumType.STRING)
    @Column(name = "audience", nullable = false, updatable = false)
    Audience audience;

    @Column(name = "permission", nullable = false, updatable = false)
    String permission;
}
