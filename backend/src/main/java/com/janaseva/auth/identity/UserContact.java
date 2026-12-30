package com.janaseva.auth.identity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(schema = "foundation", name = "user_contacts")
public class UserContact extends IdentityRecord {
    protected UserContact() {}

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", updatable = false)
    User user;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, updatable = false)
    ContactKind kind;

    @com.fasterxml.jackson.annotation.JsonIgnore
    @Column(name = "display_value", nullable = false, updatable = false)
    String displayValue;

    @com.fasterxml.jackson.annotation.JsonIgnore
    @Column(name = "identifier", nullable = false, updatable = false)
    String identifier;

    @Column(name = "verified_at", insertable = false, nullable = true, updatable = true)
    Instant verifiedAt;

    @Column(name = "expires_at", nullable = true, updatable = true)
    Instant expiresAt;
}
