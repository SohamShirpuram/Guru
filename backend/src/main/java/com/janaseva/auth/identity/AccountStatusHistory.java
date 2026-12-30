package com.janaseva.auth.identity;

import jakarta.persistence.*;

@Entity
@Table(schema = "foundation", name = "account_status_history")
public class AccountStatusHistory extends IdentityRecord {
    protected AccountStatusHistory() {}

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", updatable = false)
    User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "actor_id", updatable = false)
    User actor;

    @Enumerated(EnumType.STRING)
    @Column(name = "previous_status", nullable = true, updatable = false)
    AccountState previousStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "new_status", nullable = false, updatable = false)
    AccountState newStatus;

    @Column(name = "reason_code", nullable = false, updatable = false)
    String reasonCode;
}
