package com.janaseva.auth.rbac;

import com.janaseva.common.BusinessException;
import com.janaseva.common.IdempotencyService;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.lang.reflect.Field;
import java.security.interfaces.RSAPrivateCrtKey;
import java.time.Clock;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Phase 8: GURU V3 OAuth2 Client Credentials machine authentication (5-minute RS256 service JWTs).
 */
@Service
public class MachineAuthService {
    public record MachineToken(String accessToken, String tokenType, long expiresInSeconds, String audience, Set<String> scopes) {}

    private final JdbcTemplate db;
    private final HumanKeys keys;
    private final Clock clock;

    public MachineAuthService(JdbcTemplate db, HumanKeys keys, Clock clock) {
        this.db = db;
        this.keys = keys;
        this.clock = clock;
    }

    public MachineToken issueToken(String clientCode, String rawSecret) {
        if (clientCode == null || clientCode.isBlank() || rawSecret == null || rawSecret.isBlank()) {
            throw new BusinessException(HttpStatus.UNAUTHORIZED, "INVALID_CLIENT", "Invalid machine credentials");
        }
        String digest = IdempotencyService.sha256(rawSecret);
        var rows = db.query("""
            select service_id, audience, status, credential_version
            from foundation.verify_service_secret(?, ?)
            """, (rs, n) -> new Object[] {
                rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getLong(4)
            }, clientCode.strip(), digest);
        if (rows.isEmpty()) {
            throw new BusinessException(HttpStatus.UNAUTHORIZED, "INVALID_CLIENT", "Invalid machine credentials");
        }
        UUID serviceId = (UUID) rows.getFirst()[0];
        String audience = (String) rows.getFirst()[1];
        long credVer = (long) rows.getFirst()[3];

        List<String> perms = db.queryForList("""
            select permission from foundation.service_permissions where service_id = ? and audience = ?
            """, String.class, serviceId, audience);
        Set<String> scopes = Set.copyOf(perms);

        String jwt = signMachineJwt(serviceId, audience, credVer, scopes);
        return new MachineToken(jwt, "Bearer", 300L, audience, scopes);
    }

    public Actor verifyMachineToken(String token, Actor.Audience expectedAudience) {
        try {
            SignedJWT jwt = SignedJWT.parse(token);
            var h = jwt.getHeader();
            var c = jwt.getJWTClaimsSet();
            Instant now = clock.instant();
            if (!JWSAlgorithm.RS256.equals(h.getAlgorithm()) || !List.of(expectedAudience.name()).equals(c.getAudience())
                    || c.getExpirationTime() == null || !now.isBefore(c.getExpirationTime().toInstant())) {
                return null;
            }
            UUID serviceId = UUID.fromString(c.getSubject());
            long ver = c.getLongClaim("ver");
            var rows = db.query("""
                select status, credential_version from foundation.service_accounts
                where id = ? and audience = ? and status = 'ACTIVE' and credential_version = ?
                """, (rs, n) -> rs.getString(1), serviceId, expectedAudience.name(), ver);
            if (rows.isEmpty()) return null;

            @SuppressWarnings("unchecked")
            List<String> scopes = (List<String>) c.getClaim("scp");
            return new Actor(serviceId, Actor.Kind.SERVICE, "ACTIVE", ver, Actor.Assurance.MACHINE,
                    null, serviceId, expectedAudience, Set.copyOf(scopes), Set.of());
        } catch (Exception ex) {
            return null;
        }
    }

    private String signMachineJwt(UUID serviceId, String audience, long ver, Set<String> scopes) {
        if (keys.active == null) {
            throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE, "SIGNING_UNAVAILABLE", "Signing key unavailable");
        }
        try {
            Field pkField = HumanKeys.class.getDeclaredField("privateKey");
            pkField.setAccessible(true);
            RSAPrivateCrtKey pk = (RSAPrivateCrtKey) pkField.get(keys);
            Field issField = HumanKeys.class.getDeclaredField("issuer");
            issField.setAccessible(true);
            String issuer = (String) issField.get(keys);

            Instant now = clock.instant();
            var jwt = new SignedJWT(
                    new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(keys.active).type(new JOSEObjectType("at+jwt")).build(),
                    new JWTClaimsSet.Builder()
                            .issuer(issuer)
                            .subject(serviceId.toString())
                            .audience(audience)
                            .issueTime(Date.from(now))
                            .expirationTime(Date.from(now.plusSeconds(300)))
                            .jwtID(UUID.randomUUID().toString())
                            .claim("ver", ver)
                            .claim("scp", List.copyOf(scopes))
                            .build());
            jwt.sign(new RSASSASigner(pk));
            return jwt.serialize();
        } catch (Exception ex) {
            throw new IllegalStateException("Machine JWT signing failed", ex);
        }
    }
}
