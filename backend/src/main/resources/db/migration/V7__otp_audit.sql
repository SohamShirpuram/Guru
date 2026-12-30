SET LOCAL search_path = pg_catalog, foundation;

CREATE TABLE foundation.otp_audit_events (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    challenge_id uuid NOT NULL,
    user_id uuid REFERENCES users(id) ON DELETE RESTRICT,
    transaction_id uuid NOT NULL,
    channel varchar NOT NULL CHECK (channel IN ('EMAIL','SMS','WHATSAPP')),
    purpose varchar NOT NULL CHECK (purpose IN (
        'REGISTRATION','PASSWORDLESS_LOGIN','EMAIL_VERIFICATION','MOBILE_VERIFICATION',
        'PASSWORD_RESET','MFA_VERIFICATION','ACCOUNT_ACTIVATION','SENSITIVE_OPERATION_VERIFICATION')),
    masked_destination varchar(128) NOT NULL CHECK (length(masked_destination) > 0),
    event_type varchar NOT NULL CHECK (event_type IN (
        'REQUESTED','DELIVERED','DELIVERY_FAILED','VERIFIED','FAILED_ATTEMPT',
        'EXPIRED','CONSUMED','RATE_LIMITED','REPLAY_BLOCKED')),
    delivery_status varchar CHECK (delivery_status IN ('PENDING','SENT','FAILED','RETRYABLE_FAILURE','REJECTED')),
    failure_reason varchar(64),
    provider_message_id varchar(128),
    correlation_id uuid NOT NULL,
    occurred_at timestamptz NOT NULL
);

CREATE INDEX otp_audit_by_user ON foundation.otp_audit_events(user_id, occurred_at DESC);
CREATE INDEX otp_audit_by_challenge ON foundation.otp_audit_events(challenge_id, occurred_at DESC);

DO $$
BEGIN
    IF EXISTS (SELECT FROM pg_roles WHERE rolname='municipal_app') THEN
        GRANT SELECT, INSERT ON foundation.otp_audit_events TO municipal_app;
    END IF;
END;
$$;
