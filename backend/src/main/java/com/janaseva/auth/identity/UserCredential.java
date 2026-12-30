package com.janaseva.auth.identity;

import jakarta.persistence.*;

@Entity
@Table(schema = "foundation", name = "user_credentials")
public class UserCredential extends IdentityRecord {
    protected UserCredential() {}

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", updatable = false)
    User user;

    @com.fasterxml.jackson.annotation.JsonIgnore
    @Column(name = "password_hash", nullable = false, updatable = true)
    String passwordHash;
}
