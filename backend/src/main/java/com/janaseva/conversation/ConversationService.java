package com.janaseva.conversation;

import com.janaseva.common.AppLanguage;
import com.janaseva.common.BusinessException;
import com.janaseva.common.FeatureFlags;
import com.janaseva.common.ResilienceExecutor;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Module 4: GURU chatbot conversation management with owner isolation, Redis temp context, and AI fallback.
 */
@Service
public class ConversationService {
    public record ConversationView(UUID id, UUID ownerId, String ownerKind, UUID municipalityId,
                                   AppLanguage language, String mode, String status,
                                   String extractedJson, String missingFields, Instant expiresAt) {}

    public record TurnResult(UUID conversationId, String reply, String extractedJson,
                             String missingFields, boolean usedManualFallback) {}

    private final JdbcTemplate db;
    private final StringRedisTemplate redis;
    private final FeatureFlags flags;
    private final Clock clock;
    private final ResilienceExecutor breaker;

    public ConversationService(JdbcTemplate db, StringRedisTemplate redis, FeatureFlags flags, Clock clock) {
        this.db = db;
        this.redis = redis;
        this.flags = flags;
        this.clock = clock;
        this.breaker = new ResilienceExecutor(3, 30_000, clock);
    }

    @Transactional
    public ConversationView start(UUID ownerId, String ownerKind, UUID municipalityId, AppLanguage lang, String mode) {
        if (!"GURU_PREPARES".equals(mode) && !"MANUAL".equals(mode)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_MODE", "Mode must be GURU_PREPARES or MANUAL");
        }
        UUID id = UUID.randomUUID();
        Instant expires = clock.instant().plusSeconds(3600);
        db.update("""
            insert into foundation.guru_conversations(
                id, owner_id, owner_kind, municipality_id, language, mode, status, expires_at)
            values (?, ?, ?, ?, ?, ?, 'ACTIVE', ?)
            """, id, ownerId, ownerKind, municipalityId, lang.name(), mode, Timestamp.from(expires));
        cacheContextQuietly(id, "{\"language\":\"" + lang.name() + "\",\"mode\":\"" + mode + "\"}");
        return getOwned(id, ownerId);
    }

    @Transactional
    public TurnResult addUserMessage(UUID conversationId, UUID ownerId, String inputType, String content) {
        var conv = getOwned(conversationId, ownerId);
        if (!"ACTIVE".equals(conv.status()) || !clock.instant().isBefore(conv.expiresAt())) {
            db.update("update foundation.guru_conversations set status = 'EXPIRED', updated_at = now() where id = ?", conversationId);
            throw new BusinessException(HttpStatus.GONE, "CONVERSATION_EXPIRED", "Conversation has expired");
        }
        db.update("""
            insert into foundation.guru_messages(conversation_id, sender, input_type, content)
            values (?, 'USER', ?, ?)
            """, conversationId, inputType, content);

        if ("MANUAL".equals(conv.mode()) || "DISABLED".equals(flags.getAiMode())) {
            String fallbackReply = localizedFallback(conv.language());
            db.update("insert into foundation.guru_messages(conversation_id, sender, input_type, content) values (?, 'SYSTEM', 'TEXT', ?)",
                    conversationId, fallbackReply);
            return new TurnResult(conversationId, fallbackReply, conv.extractedJson(), conv.missingFields(), true);
        }

        // MOCK / resilience-wrapped extraction (never sends secrets/tokens/OTPs)
        TurnResult aiResult = breaker.executeWithRetry(2, () -> simulateOrCallAi(conv, content), () -> {
            String msg = localizedFallback(conv.language());
            return new TurnResult(conversationId, msg, conv.extractedJson(), "[\"ward\",\"description\"]", true);
        });

        db.update("""
            update foundation.guru_conversations
            set extracted_json = ?, missing_fields = ?, updated_at = now()
            where id = ?
            """, aiResult.extractedJson(), aiResult.missingFields(), conversationId);
        db.update("insert into foundation.guru_messages(conversation_id, sender, input_type, content) values (?, 'GURU', 'TEXT', ?)",
                conversationId, aiResult.reply());
        cacheContextQuietly(conversationId, aiResult.extractedJson());
        return aiResult;
    }

    public ConversationView getOwned(UUID conversationId, UUID ownerId) {
        var rows = db.query("""
            select id, owner_id, owner_kind, municipality_id, language, mode, status, extracted_json, missing_fields, expires_at
            from foundation.guru_conversations
            where id = ? and owner_id = ?
            """, (rs, n) -> new ConversationView(
                rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3),
                rs.getObject(4, UUID.class), AppLanguage.valueOf(rs.getString(5)),
                rs.getString(6), rs.getString(7), rs.getString(8), rs.getString(9),
                rs.getTimestamp(10).toInstant()), conversationId, ownerId);
        if (rows.isEmpty()) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "CONVERSATION_NOT_FOUND", "Conversation not found");
        }
        return rows.getFirst();
    }

    public List<String> getMessages(UUID conversationId, UUID ownerId) {
        getOwned(conversationId, ownerId);
        return db.queryForList("select content from foundation.guru_messages where conversation_id = ? order by created_at asc",
                String.class, conversationId);
    }

    private TurnResult simulateOrCallAi(ConversationView conv, String content) {
        boolean hasLocation = content.toLowerCase().contains("ward") || content.toLowerCase().contains("road");
        String missing = hasLocation ? "[]" : "[\"location\"]";
        String extracted = "{\"summary\":\"" + content.replace("\"", "'") + "\",\"aiSuggested\":true}";
        String reply = switch (conv.language()) {
            case MR -> hasLocation ? "तक्रार मसुदा तयार आहे. कृपया तपासून पुष्टी करा." : "कृपया प्रभाग किंवा ठिकाण सांगा.";
            case HI -> hasLocation ? "शिकायत ड्राफ्ट तैयार है। कृपया समीक्षा कर पुष्टि करें।" : "कृपया वार्ड या स्थान बताएं।";
            case EN -> hasLocation ? "Draft prepared. Please review and confirm." : "Please provide your ward or location.";
        };
        return new TurnResult(conv.id(), reply, extracted, missing, false);
    }

    private static String localizedFallback(AppLanguage lang) {
        return switch (lang) {
            case MR -> "AI सहाय्य उपलब्ध नाही. कृपया मसुदा स्वतः भरा.";
            case HI -> "AI सहायता उपलब्ध नहीं है। कृपया ड्राफ्ट स्वयं भरें।";
            case EN -> "AI assistance unavailable. Please complete the complaint form manually.";
        };
    }

    private void cacheContextQuietly(UUID conversationId, String json) {
        try {
            redis.opsForValue().set("conv:ctx:" + conversationId, json, Duration.ofMinutes(30));
        } catch (RuntimeException ignored) {
            // Redis is non-authoritative cache only; PostgreSQL holds durable conversation state.
        }
    }
}
