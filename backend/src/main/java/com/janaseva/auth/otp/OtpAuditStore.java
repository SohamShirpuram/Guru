package com.janaseva.auth.otp;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.Objects;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Repository
public class OtpAuditStore {
    private final JdbcTemplate db;
    private final TransactionTemplate tx;
    private final Clock clock;

    public OtpAuditStore(JdbcTemplate db, PlatformTransactionManager manager, Clock clock) {
        this.db = db;
        this.tx = new TransactionTemplate(manager);
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.tx.setTimeout(5);
        this.clock = clock;
    }

    public void record(
            UUID challengeId,
            UUID userId,
            UUID transactionId,
            OtpChannel channel,
            OtpPurpose purpose,
            String maskedDestination,
            String eventType,
            OtpDomain.DeliveryStatus deliveryStatus,
            String failureReason,
            String providerMessageId) {
        UUID correlation;
        try {
            correlation = UUID.fromString(Objects.toString(MDC.get("correlation"), ""));
        } catch (IllegalArgumentException invalid) {
            correlation = UUID.randomUUID();
        }
        UUID finalCorrelation = correlation;
        tx.executeWithoutResult(status -> db.update("""
            insert into foundation.otp_audit_events(
                challenge_id, user_id, transaction_id, channel, purpose,
                masked_destination, event_type, delivery_status, failure_reason,
                provider_message_id, correlation_id, occurred_at)
            values (?, (select id from foundation.users where id=?), ?,?,?,?,?,?,?,?,?,?)
            """,
                challengeId,
                userId,
                transactionId,
                channel.name(),
                purpose.name(),
                maskedDestination,
                eventType,
                deliveryStatus == null ? null : deliveryStatus.name(),
                failureReason == null ? null : failureReason.substring(0, Math.min(64, failureReason.length())),
                providerMessageId == null ? null : providerMessageId.substring(0, Math.min(128, providerMessageId.length())),
                finalCorrelation,
                Timestamp.from(clock.instant())));
    }
}
