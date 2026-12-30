package com.janaseva.auth.identity;

import jakarta.persistence.*;

@Entity
@Table(schema = "foundation", name = "municipalities")
public class Municipality extends IdentityRecord {
    protected Municipality() {}

    @Column(name = "code", nullable = false, updatable = false)
    String code;

    @Column(name = "name", nullable = false, updatable = true)
    String name;
}
