package com.janaseva.auth.identity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(schema = "foundation", name = "account_invitations")
public class AccountInvitation extends IdentityRecord {
    protected AccountInvitation() {}

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", updatable = false)
    User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "invited_by", updatable = false)
    User invitedBy;

    @com.fasterxml.jackson.annotation.JsonIgnore
    @Column(name = "token_digest", nullable = false, updatable = false)
    String tokenDigest;

    @Column(name = "expires_at", nullable = false, updatable = true)
    Instant expiresAt;

    @Column(name = "consumed_at", nullable = true, updatable = true)
    Instant consumedAt;
}
