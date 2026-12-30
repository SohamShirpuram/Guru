package com.janaseva.auth.identity;

import jakarta.persistence.*;

@Entity
@Table(schema = "foundation", name = "external_identities")
public class ExternalIdentity extends IdentityRecord {
    protected ExternalIdentity() {}

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", updatable = false)
    User user;

    @Column(name = "provider", nullable = false, updatable = false)
    String provider;

    @Column(name = "issuer", nullable = false, updatable = false)
    String issuer;

    @com.fasterxml.jackson.annotation.JsonIgnore
    @Column(name = "subject", nullable = false, updatable = false)
    String subject;
}
