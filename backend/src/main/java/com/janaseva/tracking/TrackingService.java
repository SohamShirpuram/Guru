package com.janaseva.tracking;

import com.janaseva.common.BusinessException;
import com.janaseva.common.IdempotencyService;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Module 17 (Part B): Citizen and unguessable-token guest complaint tracking without PII leakage.
 */
@Service
public class TrackingService {
    public record TrackingView(String publicRef, String status, String severity) {}

    private final JdbcTemplate db;

    public TrackingService(JdbcTemplate db) {
        this.db = db;
    }

    public TrackingView trackForCitizen(String publicRef, UUID citizenId) {
        var rows = db.query("""
            select public_ref, status, severity from foundation.grievances
            where public_ref = ? and owner_id = ? and owner_kind = 'CITIZEN' and soft_deleted = false
            """, (rs, n) -> new TrackingView(rs.getString(1), rs.getString(2), rs.getString(3)), publicRef, citizenId);
        if (rows.isEmpty()) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "TRACKING_NOT_FOUND", "Complaint not found");
        }
        return rows.getFirst();
    }

    public TrackingView trackForGuest(String publicRef, String rawGuestToken) {
        if (rawGuestToken == null || rawGuestToken.isBlank()) {
            throw new BusinessException(HttpStatus.UNAUTHORIZED, "GUEST_TOKEN_REQUIRED", "Tracking credential required");
        }
        String tokenHash = IdempotencyService.sha256(rawGuestToken);
        var rows = db.query("""
            select public_ref, status, severity from foundation.grievances
            where public_ref = ? and owner_kind = 'GUEST' and guest_token_hash = ? and soft_deleted = false
            """, (rs, n) -> new TrackingView(rs.getString(1), rs.getString(2), rs.getString(3)), publicRef, tokenHash);
        if (rows.isEmpty()) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "INVALID_TRACKING_CREDENTIAL", "Invalid tracking credential");
        }
        return rows.getFirst();
    }
}
