package com.janaseva.auth.identity;

import jakarta.persistence.*;

@Entity
@Table(schema = "foundation", name = "permissions")
public class Permission extends IdentityRecord {
    protected Permission() {}

    @Column(name = "code", nullable = false, updatable = false)
    String code;
}
