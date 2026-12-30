package com.janaseva.auth.identity;

import jakarta.persistence.*;

@Entity
@Table(schema = "foundation", name = "officer_profiles")
public class OfficerProfile extends IdentityRecord {
    protected OfficerProfile() {}

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", updatable = false)
    User user;

    @Column(name = "code", nullable = false, updatable = false)
    String code;
}
