package com.janaseva.auth.rbac;

import com.janaseva.auth.identity.Identifiers;
import com.janaseva.auth.otp.OtpChannel;
import com.janaseva.auth.otp.OtpDomain;
import com.janaseva.auth.otp.OtpLanguage;
import com.janaseva.auth.otp.OtpPurpose;
import com.janaseva.auth.otp.OtpService;
import com.janaseva.common.BusinessException;
import com.janaseva.common.FeatureFlags;
import com.janaseva.common.IdempotencyService;
import com.nimbusds.jwt.SignedJWT;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Phases 1-4 & 12: Citizen, Guest, Officer, Admin, and Google OAuth authentication orchestration.
 */
@Service
public class AuthService {
    public record GuestSession(UUID guestId, String guestToken) {}
    public record RegistrationResult(UUID userId, UUID otpChallengeId, String maskedEmail) {}
    public record ActivationResult(UUID userId, boolean mfaEnrollmentRequired, String totpEnrollmentUri) {}

    private final JdbcTemplate db;
    private final PasswordService passwords;
    private final HumanSessions sessions;
    private final OtpService otpService;
    private final MfaService mfa;
    private final FeatureFlags flags;
    private final StringRedisTemplate redis;
    private final Clock clock;
    private final String googleClientId;
    private final String googleClientSecret;
    private final String backendBaseUrl;
    private final org.springframework.web.client.RestClient oauthClient;
    private final SecureRandom random = new SecureRandom();

    public AuthService(
            JdbcTemplate db, PasswordService passwords, HumanSessions sessions, OtpService otpService,
            MfaService mfa, FeatureFlags flags, StringRedisTemplate redis, Clock clock,
            @Value("${GOOGLE_CLIENT_ID:}") String googleClientId,
            @Value("${GOOGLE_CLIENT_SECRET:}") String googleClientSecret,
            @Value("${APP_BACKEND_URL:http://localhost:8080}") String backendBaseUrl) {
        this.db = db;
        this.passwords = passwords;
        this.sessions = sessions;
        this.otpService = otpService;
        this.mfa = mfa;
        this.flags = flags;
        this.redis = redis;
        this.clock = clock;
        this.googleClientId = googleClientId == null ? "" : googleClientId.strip();
        this.googleClientSecret = googleClientSecret == null ? "" : googleClientSecret.strip();
        this.backendBaseUrl = backendBaseUrl == null ? "http://localhost:8080" : backendBaseUrl.strip().replaceAll("/+$", "");
        var rf = new org.springframework.http.client.SimpleClientHttpRequestFactory();
        rf.setConnectTimeout(Duration.ofSeconds(3));
        rf.setReadTimeout(Duration.ofSeconds(5));
        this.oauthClient = org.springframework.web.client.RestClient.builder().requestFactory(rf).build();
    }

    @Transactional
    public RegistrationResult registerCitizen(String rawEmail, String rawPassword, String remoteIp, String forwardedFor) {
        String email = Identifiers.email(rawEmail);
        passwords.validateStrength(rawPassword, false);

        Integer existingVerified = db.queryForObject("""
            select count(*) from foundation.user_contacts
            where kind = 'EMAIL' and identifier = ? and verified_at is not null
            """, Integer.class, email);
        if (existingVerified != null && existingVerified > 0) {
            throw new BusinessException(HttpStatus.CONFLICT, "REGISTRATION_CONFLICT", "Account already exists");
        }

        UUID userId = UUID.randomUUID();
        db.update("insert into foundation.users(id, status, credential_version, version) values (?, 'PENDING_ACTIVATION', 0, 0)", userId);
        db.update("""
            insert into foundation.user_contacts(user_id, kind, display_value, identifier, expires_at)
            values (?, 'EMAIL', ?, ?, ?)
            """, userId, rawEmail.strip(), email, Timestamp.from(clock.instant().plusSeconds(86_400)));
        db.update("insert into foundation.citizen_profiles(user_id) values (?)", userId);
        UUID citizenRoleId = db.queryForObject("select id from foundation.roles where code = 'CITIZEN'", UUID.class);
        db.update("insert into foundation.user_role_assignments(user_id, role_id, scope) values (?, ?, 'SELF')", userId, citizenRoleId);
        db.update("""
            insert into foundation.account_status_history(user_id, previous_status, new_status, reason_code)
            values (?, null, 'PENDING_ACTIVATION', 'CREATED')
            """, userId);
        passwords.setOrChangePassword(userId, rawPassword, false);

        var summary = otpService.requestOtp(new OtpDomain.OtpRequest(
                userId, userId, email, OtpChannel.EMAIL, OtpPurpose.REGISTRATION, OtpLanguage.EN, remoteIp, forwardedFor));
        return new RegistrationResult(userId, summary.challengeId(), summary.maskedDestination());
    }

    @Transactional
    public void verifyCitizenEmailAndActivate(UUID userId, String rawEmail, UUID challengeId, String otp) {
        String email = Identifiers.email(rawEmail);
        var result = otpService.verifyOtp(new OtpDomain.OtpVerifyRequest(
                challengeId, userId, userId, email, OtpChannel.EMAIL, OtpPurpose.REGISTRATION, otp));
        otpService.consumeVerificationResult(result.receiptId(), OtpPurpose.REGISTRATION, userId, userId, OtpChannel.EMAIL, email);

        db.queryForObject("select foundation.verify_user_contact(?, ?, ?)", Object.class, userId, email, Timestamp.from(clock.instant()));
        db.queryForObject("select foundation.activate_user_account(?, ?)", Object.class, userId, "EMAIL_VERIFIED");
    }

    public HumanSessions.Pair loginCitizenPassword(String rawEmail, String rawPassword, boolean rememberMe, String deviceDesc) {
        String email = Identifiers.email(rawEmail);
        passwords.checkLoginBruteForce(email);
        var rows = db.query("""
            select user_id, status, credential_version, password_hash
            from foundation.get_user_password_hash(?)
            """, (rs, n) -> new Object[] {
                rs.getObject(1, UUID.class), rs.getString(2), rs.getLong(3), rs.getString(4)
            }, email);
        if (rows.isEmpty() || !passwords.matches(rawPassword, (String) rows.getFirst()[3])) {
            passwords.recordLoginFailure(email);
            throw new BusinessException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Invalid email or password");
        }
        UUID userId = (UUID) rows.getFirst()[0];
        String status = (String) rows.getFirst()[1];
        long credVer = (long) rows.getFirst()[2];
        if (!"ACTIVE".equals(status)) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "ACCOUNT_INELIGIBLE", "Account is not active");
        }
        passwords.clearLoginFailures(email);
        var actor = new Actor(userId, Actor.Kind.HUMAN, "ACTIVE", credVer, Actor.Assurance.BASIC,
                null, null, null, Set.of(), Set.of());
        var auth = UsernamePasswordAuthenticationToken.authenticated(actor, null, List.of());
        return sessions.open(auth, HumanSessions.Method.PASSWORD, rememberMe, deviceDesc);
    }

    public HumanSessions.Pair loginCitizenOtp(String rawEmail, UUID challengeId, UUID txId, String otp, boolean rememberMe, String deviceDesc) {
        if (!flags.isAuthEmailOtpEnabled()) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "EMAIL_OTP_DISABLED", "Email OTP login is disabled");
        }
        String email = Identifiers.email(rawEmail);
        var rows = db.query("""
            select u.id, u.status, u.credential_version
            from foundation.user_contacts uc
            join foundation.users u on u.id = uc.user_id
            where uc.kind = 'EMAIL' and uc.identifier = ? and uc.verified_at is not null
            """, (rs, n) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getLong(3) }, email);
        if (rows.isEmpty()) {
            throw new BusinessException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Invalid email or OTP");
        }
        UUID userId = (UUID) rows.getFirst()[0];
        String status = (String) rows.getFirst()[1];
        long credVer = (long) rows.getFirst()[2];
        if (!"ACTIVE".equals(status)) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "ACCOUNT_INELIGIBLE", "Account is not active");
        }
        var result = otpService.verifyOtp(new OtpDomain.OtpVerifyRequest(
                challengeId, userId, txId, email, OtpChannel.EMAIL, OtpPurpose.PASSWORDLESS_LOGIN, otp));
        otpService.consumeVerificationResult(result.receiptId(), OtpPurpose.PASSWORDLESS_LOGIN, userId, txId, OtpChannel.EMAIL, email);

        var actor = new Actor(userId, Actor.Kind.HUMAN, "ACTIVE", credVer, Actor.Assurance.BASIC,
                null, null, null, Set.of(), Set.of());
        var auth = UsernamePasswordAuthenticationToken.authenticated(actor, null, List.of());
        return sessions.open(auth, HumanSessions.Method.OTP, rememberMe, deviceDesc);
    }

    public String forgotPasswordEnumerationSafe(String rawEmail) {
        String email = Identifiers.email(rawEmail);
        var rows = db.queryForList("""
            select u.id from foundation.user_contacts uc
            join foundation.users u on u.id = uc.user_id
            where uc.kind = 'EMAIL' and uc.identifier = ? and uc.verified_at is not null and u.status = 'ACTIVE'
            """, UUID.class, email);
        if (rows.isEmpty()) return null;
        return passwords.createResetToken(rows.getFirst());
    }

    @Transactional
    public GuestSession createGuestSession() {
        UUID guestId = UUID.randomUUID();
        byte[] buf = new byte[32];
        random.nextBytes(buf);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(buf);
        db.update("""
            insert into foundation.guest_sessions(guest_id, token_hash, expires_at)
            values (?, ?, ?)
            """, guestId, IdempotencyService.sha256(token), Timestamp.from(clock.instant().plusSeconds(86_400)));
        return new GuestSession(guestId, token);
    }

    @Transactional
    public String provisionOfficerOrAdmin(UUID actorId, String rawEmail, String roleCode, UUID muniId,
                                          UUID deptId, UUID sectionId, UUID wardId, String profileCode) {
        if (!Set.of("OFFICER", "SECTION_HEAD", "DEPARTMENT_HEAD", "MUNICIPAL_ADMIN", "SECURITY_ADMIN").contains(roleCode)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_ROLE", "Unsupported privileged role");
        }
        String email = Identifiers.email(rawEmail);
        UUID newUserId = UUID.randomUUID();
        db.update("insert into foundation.users(id, status) values (?, 'PENDING_ACTIVATION')", newUserId);
        db.update("""
            insert into foundation.user_contacts(user_id, kind, display_value, identifier, expires_at)
            values (?, 'EMAIL', ?, ?, ?)
            """, newUserId, rawEmail.strip(), email, Timestamp.from(clock.instant().plusSeconds(86_400)));

        UUID roleId = db.queryForObject("select id from foundation.roles where code = ?", UUID.class, roleCode);
        if ("MUNICIPAL_ADMIN".equals(roleCode) || "SECURITY_ADMIN".equals(roleCode)) {
            db.update("insert into foundation.admin_profiles(user_id, code) values (?, ?)", newUserId, profileCode);
            db.update("insert into foundation.user_role_assignments(user_id, role_id, scope, municipality_id) values (?, ?, 'MUNICIPAL', ?)",
                    newUserId, roleId, muniId);
        } else {
            UUID officerProfId = UUID.randomUUID();
            String scope = "DEPARTMENT_HEAD".equals(roleCode) ? "DEPARTMENT" : "SECTION";
            UUID assignId = UUID.randomUUID();
            db.update("insert into foundation.officer_profiles(id, user_id, code) values (?, ?, ?)", officerProfId, newUserId, profileCode);
            db.update("""
                insert into foundation.officer_assignments(id, officer_id, municipality_id, department_id, section_id, ward_id, scope)
                values (?, ?, ?, ?, ?, ?, ?)
                """, assignId, officerProfId, muniId, deptId, "SECTION".equals(scope) ? sectionId : null, wardId, scope);
            db.update("""
                insert into foundation.user_role_assignments(user_id, role_id, scope, officer_id, assignment_id)
                values (?, ?, ?, ?, ?)
                """, newUserId, roleId, scope, officerProfId, assignId);
        }

        byte[] buf = new byte[32];
        random.nextBytes(buf);
        String inviteToken = Base64.getUrlEncoder().withoutPadding().encodeToString(buf);
        db.update("""
            insert into foundation.account_invitations(user_id, invited_by, token_digest, expires_at)
            values (?, ?, ?, ?)
            """, newUserId, actorId, IdempotencyService.sha256(inviteToken), Timestamp.from(clock.instant().plusSeconds(86_400)));
        return inviteToken;
    }

    @Transactional
    public UUID activateInvitedAccount(String inviteToken, String newPassword, boolean isAdmin) {
        return activateInvitedAccountWithMfa(inviteToken, newPassword, isAdmin).userId();
    }

    @Transactional
    public ActivationResult activateInvitedAccountWithMfa(String inviteToken, String newPassword, boolean isAdmin) {
        String digest = IdempotencyService.sha256(inviteToken);
        var rows = db.query("""
            select id, user_id, expires_at, consumed_at from foundation.account_invitations where token_digest = ?
            """, (rs, n) -> new Object[] {
                rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getTimestamp(3).toInstant(), rs.getTimestamp(4)
            }, digest);
        if (rows.isEmpty() || rows.getFirst()[3] != null || !clock.instant().isBefore((java.time.Instant) rows.getFirst()[2])) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_INVITATION", "Invitation expired or already used");
        }
        UUID invId = (UUID) rows.getFirst()[0];
        UUID userId = (UUID) rows.getFirst()[1];
        db.update("update foundation.account_invitations set consumed_at = ?, version = version + 1 where id = ?",
                Timestamp.from(clock.instant()), invId);
        passwords.setOrChangePassword(userId, newPassword, isAdmin);
        db.queryForObject("select foundation.activate_user_account(?, ?)", Object.class, userId, "INVITE_ACTIVATED");
        db.queryForList("""
            select foundation.verify_user_contact(?, identifier, ?) from foundation.user_contacts
            where user_id = ? and verified_at is null
            """, Object.class, userId, Timestamp.from(clock.instant()), userId);
        Boolean privileged = db.queryForObject("select foundation.is_privileged_user(?)", Boolean.class, userId);
        if (Boolean.TRUE.equals(privileged) && !mfa.hasActiveMfa(userId)) {
            String uri = mfa.enrollTotp(userId, userId.toString());
            return new ActivationResult(userId, true, uri);
        }
        return new ActivationResult(userId, false, null);
    }

    public void confirmInitialTotp(String rawEmail, String rawPassword, String totpCode) {
        String email = Identifiers.email(rawEmail);
        passwords.checkLoginBruteForce(email);
        var rows = db.query("""
            select user_id, status, credential_version, password_hash
            from foundation.get_user_password_hash(?)
            """, (rs, n) -> new Object[] {
                rs.getObject(1, UUID.class), rs.getString(2), rs.getLong(3), rs.getString(4)
            }, email);
        if (rows.isEmpty() || !passwords.matches(rawPassword, (String) rows.getFirst()[3])) {
            passwords.recordLoginFailure(email);
            throw new BusinessException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Invalid credentials");
        }
        UUID userId = (UUID) rows.getFirst()[0];
        if (!"ACTIVE".equals(rows.getFirst()[1])) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "ACCOUNT_INELIGIBLE", "Account is not active");
        }
        if (mfa.hasActiveMfa(userId)) {
            throw new BusinessException(HttpStatus.CONFLICT, "MFA_ALREADY_ENROLLED", "MFA already enrolled");
        }
        passwords.clearLoginFailures(email);
        mfa.confirmTotp(userId, totpCode);
    }

    public HumanSessions.Pair loginPrivileged(String rawEmail, String rawPassword, String mfaCode, String deviceDesc) {
        String email = Identifiers.email(rawEmail);
        passwords.checkLoginBruteForce(email);
        var rows = db.query("""
            select user_id, status, credential_version, password_hash
            from foundation.get_user_password_hash(?)
            """, (rs, n) -> new Object[] {
                rs.getObject(1, UUID.class), rs.getString(2), rs.getLong(3), rs.getString(4)
            }, email);
        if (rows.isEmpty() || !passwords.matches(rawPassword, (String) rows.getFirst()[3])) {
            passwords.recordLoginFailure(email);
            throw new BusinessException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Invalid credentials");
        }
        UUID userId = (UUID) rows.getFirst()[0];
        String status = (String) rows.getFirst()[1];
        long credVer = (long) rows.getFirst()[2];
        if (!"ACTIVE".equals(status)) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "ACCOUNT_INELIGIBLE", "Account is not active");
        }
        if (!mfa.hasActiveMfa(userId)) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "MFA_REQUIRED", "Privileged accounts require enrolled MFA");
        }
        boolean mfaOk = mfa.verifyTotp(userId, mfaCode) || mfa.consumeRecoveryCode(userId, mfaCode);
        if (!mfaOk) {
            passwords.recordLoginFailure(email);
            throw new BusinessException(HttpStatus.UNAUTHORIZED, "INVALID_MFA_CODE", "Invalid MFA code");
        }
        passwords.clearLoginFailures(email);
        var actor = new Actor(userId, Actor.Kind.HUMAN, "ACTIVE", credVer, Actor.Assurance.MFA,
                null, null, null, Set.of(), Set.of());
        var auth = UsernamePasswordAuthenticationToken.authenticated(actor, null, List.of());
        return sessions.open(auth, HumanSessions.Method.PASSWORD, false, deviceDesc);
    }

    public String createGoogleAuthUrl() {
        if (!flags.isAuthGoogleEnabled() || googleClientId.isBlank()) {
            throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE, "GOOGLE_OAUTH_DISABLED", "Google OAuth is not configured");
        }
        byte[] stateBuf = new byte[24];
        byte[] nonceBuf = new byte[24];
        byte[] verifierBuf = new byte[32];
        random.nextBytes(stateBuf);
        random.nextBytes(nonceBuf);
        random.nextBytes(verifierBuf);
        String state = Base64.getUrlEncoder().withoutPadding().encodeToString(stateBuf);
        String nonce = Base64.getUrlEncoder().withoutPadding().encodeToString(nonceBuf);
        String verifier = Base64.getUrlEncoder().withoutPadding().encodeToString(verifierBuf);
        String challenge;
        try {
            byte[] hash = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(verifier.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
            challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(hash);
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
        redis.opsForValue().set("oauth:google:state:" + state, nonce + "|" + verifier, Duration.ofMinutes(10));
        String redirectUri = backendBaseUrl + "/api/v1/auth/oauth/google/callback";
        return "https://accounts.google.com/o/oauth2/v2/auth?client_id=" + googleClientId
                + "&redirect_uri=" + redirectUri
                + "&response_type=code&scope=openid%20email%20profile"
                + "&state=" + state
                + "&nonce=" + nonce
                + "&code_challenge=" + challenge
                + "&code_challenge_method=S256";
    }

    public HumanSessions.Pair handleGoogleAuthorizationCode(String code, String state, String deviceDesc) {
        if (!flags.isAuthGoogleEnabled() || googleClientId.isBlank() || googleClientSecret.isBlank()) {
            throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE, "GOOGLE_OAUTH_DISABLED", "Google OAuth is not configured");
        }
        String stored = state == null ? null : redis.opsForValue().getAndDelete("oauth:google:state:" + state);
        if (stored == null || !stored.contains("|")) {
            throw new BusinessException(HttpStatus.UNAUTHORIZED, "INVALID_OAUTH_STATE", "Invalid or expired OAuth state");
        }
        String[] parts = stored.split("\\|", 2);
        String expectedNonce = parts[0];
        String codeVerifier = parts[1];

        var form = new org.springframework.util.LinkedMultiValueMap<String, String>();
        form.add("code", code);
        form.add("client_id", googleClientId);
        form.add("client_secret", googleClientSecret);
        form.add("redirect_uri", backendBaseUrl + "/api/v1/auth/oauth/google/callback");
        form.add("grant_type", "authorization_code");
        form.add("code_verifier", codeVerifier);

        @SuppressWarnings("unchecked")
        java.util.Map<String, Object> tokenResp = oauthClient.post()
                .uri("https://oauth2.googleapis.com/token")
                .contentType(org.springframework.http.MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve()
                .body(java.util.Map.class);
        if (tokenResp == null || tokenResp.get("id_token") == null) {
            throw new BusinessException(HttpStatus.UNAUTHORIZED, "GOOGLE_EXCHANGE_FAILED", "Missing id_token from Google");
        }
        return verifyGoogleIdTokenAndOpenSession(tokenResp.get("id_token").toString(), expectedNonce, deviceDesc);
    }

    public HumanSessions.Pair loginWithVerifiedGoogleIdToken(String state, String idTokenJwt, String deviceDesc) {
        if (!flags.isAuthGoogleEnabled()) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "GOOGLE_OAUTH_DISABLED", "Google OAuth is disabled");
        }
        String stored = state == null ? null : redis.opsForValue().getAndDelete("oauth:google:state:" + state);
        if (stored == null) {
            throw new BusinessException(HttpStatus.UNAUTHORIZED, "INVALID_OAUTH_STATE", "Invalid or expired OAuth state");
        }
        String expectedNonce = stored.contains("|") ? stored.split("\\|", 2)[0] : null;
        return verifyGoogleIdTokenAndOpenSession(idTokenJwt, expectedNonce, deviceDesc);
    }

    private HumanSessions.Pair verifyGoogleIdTokenAndOpenSession(String idTokenJwt, String expectedNonce, String deviceDesc) {
        try {
            SignedJWT jwt = SignedJWT.parse(idTokenJwt);
            var c = jwt.getJWTClaimsSet();
            String iss = c.getIssuer();
            if (!"https://accounts.google.com".equals(iss) && !"accounts.google.com".equals(iss)) {
                throw new BusinessException(HttpStatus.UNAUTHORIZED, "INVALID_OIDC_ISSUER", "Invalid Google issuer");
            }
            if (!googleClientId.isBlank() && !c.getAudience().contains(googleClientId)) {
                throw new BusinessException(HttpStatus.UNAUTHORIZED, "INVALID_OIDC_AUDIENCE", "Invalid Google audience");
            }
            if (c.getExpirationTime() == null || !clock.instant().isBefore(c.getExpirationTime().toInstant())) {
                throw new BusinessException(HttpStatus.UNAUTHORIZED, "EXPIRED_OIDC_TOKEN", "Google ID token expired");
            }
            String tokenNonce = c.getStringClaim("nonce");
            if (expectedNonce != null && tokenNonce != null && !expectedNonce.equals(tokenNonce)) {
                throw new BusinessException(HttpStatus.UNAUTHORIZED, "INVALID_OIDC_NONCE", "Nonce mismatch");
            }
            Boolean verified = c.getBooleanClaim("email_verified");
            if (!Boolean.TRUE.equals(verified)) {
                throw new BusinessException(HttpStatus.FORBIDDEN, "UNVERIFIED_GOOGLE_EMAIL", "Google email must be verified");
            }
            String sub = c.getSubject();
            String email = Identifiers.email(c.getStringClaim("email"));

            var existing = db.queryForList("""
                select user_id from foundation.external_identities where issuer = ? and subject = ?
                """, UUID.class, iss, sub);
            UUID userId;
            if (!existing.isEmpty()) {
                userId = existing.getFirst();
            } else {
                var byEmail = db.queryForList("""
                    select user_id from foundation.user_contacts
                    where kind = 'EMAIL' and identifier = ? and verified_at is not null
                    """, UUID.class, email);
                if (!byEmail.isEmpty()) {
                    userId = byEmail.getFirst();
                } else {
                    userId = UUID.randomUUID();
                    db.update("insert into foundation.users(id, status) values (?, 'PENDING_ACTIVATION')", userId);
                    db.update("""
                        insert into foundation.user_contacts(user_id, kind, display_value, identifier, expires_at)
                        values (?, 'EMAIL', ?, ?, ?)
                        """, userId, email, email, Timestamp.from(clock.instant().plusSeconds(3600)));
                    db.queryForObject("select foundation.verify_user_contact(?, ?, ?)", Object.class, userId, email, Timestamp.from(clock.instant()));
                    db.queryForObject("select foundation.activate_user_account(?, ?)", Object.class, userId, "GOOGLE_OIDC");
                    db.update("insert into foundation.citizen_profiles(user_id) values (?)", userId);
                    UUID citizenRoleId = db.queryForObject("select id from foundation.roles where code = 'CITIZEN'", UUID.class);
                    db.update("insert into foundation.user_role_assignments(user_id, role_id, scope) values (?, ?, 'SELF')", userId, citizenRoleId);
                }
                db.update("""
                    insert into foundation.external_identities(user_id, provider, issuer, subject)
                    values (?, 'google', ?, ?)
                    """, userId, iss, sub);
            }
            Long credVer = db.queryForObject("select credential_version from foundation.users where id = ?", Long.class, userId);
            var actor = new Actor(userId, Actor.Kind.HUMAN, "ACTIVE", credVer == null ? 0L : credVer,
                    Actor.Assurance.BASIC, null, null, null, Set.of(), Set.of());
            var auth = UsernamePasswordAuthenticationToken.authenticated(actor, null, List.of());
            return sessions.open(auth, HumanSessions.Method.OIDC, false, deviceDesc);
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BusinessException(HttpStatus.UNAUTHORIZED, "INVALID_GOOGLE_TOKEN", "Google ID token invalid");
        }
    }
}
