package com.janaseva.common;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Bounded outbox worker supporting safe restart recovery and bounded retries.
 */
@Component
public class OutboxProcessor {
    public record OutboxEvent(UUID id, String aggregateType, UUID aggregateId, String eventType, String payload, UUID correlationId) {}

    private final JdbcTemplate db;
    private final TransactionTemplate tx;
    private final FeatureFlags flags;
    private final Clock clock;
    private final Map<String, Consumer<OutboxEvent>> handlers = new ConcurrentHashMap<>();

    public OutboxProcessor(JdbcTemplate db, PlatformTransactionManager manager, FeatureFlags flags, Clock clock) {
        this.db = db;
        this.tx = new TransactionTemplate(manager);
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.tx.setTimeout(10);
        this.flags = flags;
        this.clock = clock;
    }

    public void registerHandler(String eventType, Consumer<OutboxEvent> handler) {
        handlers.put(eventType, handler);
    }

    @Scheduled(fixedDelayString = "${jana.outbox.poll-ms:5000}")
    public void poll() {
        if (!flags.isOutboxEnabled()) return;
        processBatch(10);
    }

    public int processBatch(int limit) {
        int processed = 0;
        for (int i = 0; i < limit; i++) {
            boolean didWork = Boolean.TRUE.equals(tx.execute(status -> {
                var now = Timestamp.from(clock.instant());
                List<OutboxEvent> rows = db.query("""
                    select id, aggregate_type, aggregate_id, event_type, payload, correlation_id
                    from foundation.transactional_outbox
                    where status = 'PENDING' and next_attempt_at <= ?
                    order by created_at asc
                    limit 1
                    for update skip locked
                    """, (rs, n) -> new OutboxEvent(
                        rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class),
                        rs.getString(4), rs.getString(5), rs.getObject(6, UUID.class)), now);
                if (rows.isEmpty()) return false;
                OutboxEvent ev = rows.getFirst();
                try {
                    var handler = handlers.get(ev.eventType());
                    if (handler != null) {
                        handler.accept(ev);
                    }
                    db.update("""
                        update foundation.transactional_outbox
                        set status = 'PROCESSED', processed_at = ?, attempts = attempts + 1
                        where id = ?
                        """, now, ev.id());
                } catch (RuntimeException ex) {
                    db.update("""
                        update foundation.transactional_outbox
                        set attempts = attempts + 1,
                            status = case when attempts + 1 >= max_attempts then 'FAILED' else 'PENDING' end,
                            next_attempt_at = ?,
                            last_error = ?
                        where id = ?
                        """, Timestamp.from(clock.instant().plusSeconds(30)),
                            ex.getClass().getSimpleName(), ev.id());
                }
                return true;
            }));
            if (!didWork) break;
            processed++;
        }
        return processed;
    }
}
