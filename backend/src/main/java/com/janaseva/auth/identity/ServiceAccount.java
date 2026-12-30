package com.janaseva.auth.identity;

import jakarta.persistence.*;

@Entity
@Table(schema = "foundation", name = "service_accounts")
public class ServiceAccount extends IdentityRecord {
    protected ServiceAccount() {}

    @Column(name = "code", nullable = false, updatable = false)
    String code;

    @Enumerated(EnumType.STRING)
    @Column(name = "audience", nullable = false, updatable = false)
    Audience audience;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, updatable = true)
    ServiceState status;

    @com.fasterxml.jackson.annotation.JsonIgnore
    @Column(name = "secret_digest", nullable = true, updatable = true)
    String secretDigest;

    @Column(name = "credential_version", nullable = false, updatable = true)
    long credentialVersion;
}
