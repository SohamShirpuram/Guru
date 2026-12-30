package com.janaseva.auth.identity;

import jakarta.persistence.*;

@Entity
@Table(schema = "foundation", name = "admin_profiles")
public class AdminProfile extends IdentityRecord {
    protected AdminProfile() {}

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", updatable = false)
    User user;

    @Column(name = "code", nullable = false, updatable = false)
    String code;
}
