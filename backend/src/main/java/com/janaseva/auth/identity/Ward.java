package com.janaseva.auth.identity;

import jakarta.persistence.*;

@Entity
@Table(schema = "foundation", name = "wards")
public class Ward extends IdentityRecord {
    protected Ward() {}

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "municipality_id", updatable = false)
    Municipality municipality;

    @Column(name = "code", nullable = false, updatable = false)
    String code;

    @Column(name = "name", nullable = false, updatable = true)
    String name;
}
