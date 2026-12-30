package com.janaseva.auth.identity;

import jakarta.persistence.*;

@Entity
@Table(schema = "foundation", name = "users")
public class User extends IdentityRecord {
    protected User() {}

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, updatable = true)
    AccountState status;

    @Column(name = "credential_version", nullable = false, updatable = true)
    long credentialVersion;
}
