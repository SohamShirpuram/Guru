package com.janaseva.auth.identity;

enum AccountState {
    PENDING_ACTIVATION,
    ACTIVE,
    TEMPORARILY_LOCKED,
    VERIFICATION_REQUIRED,
    SUSPENDED,
    DEACTIVATED
}
