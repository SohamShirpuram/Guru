package com.janaseva.auth.rbac;

import com.janaseva.auth.otp.MockOtpDeliveryAdapter;
import com.janaseva.common.BusinessException;
import com.janaseva.common.IdempotencyService;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.security.interfaces.RSAPrivateKey;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Testcontainers
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class FullAuthAndBusinessSecurityIT {
    @Container static final PostgreSQLContainer db = new PostgreSQLContainer(org.testcontainers.utility.DockerImageName.parse("pgvector/pgvector:pg17").asCompatibleSubstituteFor("postgres"));
    @Container static final GenericContainer<?> cache = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);
    @TempDir static Path keyDir;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) throws Exception {
        var gen = KeyPairGenerator.getInstance("RSA");
        gen.initialize(2048);
        var kp = gen.generateKeyPair();
        Files.write(keyDir.resolve("active.pk8"), kp.getPrivate().getEncoded());
        r.add("JANA_TEST_KEYS", () -> keyDir.toAbsolutePath().toString());
        r.add("spring.datasource.url", db::getJdbcUrl);
        r.add("spring.datasource.username", db::getUsername);
        r.add("spring.datasource.password", db::getPassword);
        r.add("spring.flyway.user", db::getUsername);
        r.add("spring.flyway.password", db::getPassword);
        r.add("spring.data.redis.host", cache::getHost);
        r.add("spring.data.redis.port", () -> cache.getMappedPort(6379));
        r.add("jana.features.business-api-enabled", () -> "true");
        r.add("GOOGLE_CLIENT_ID", () -> "test-google-client");
        r.add("GOOGLE_CLIENT_SECRET", () -> "test-google-secret");
        r.add("jana.otp.mock-enabled", () -> "true");
    }

    @Autowired AuthService auth;
    @Autowired PasswordService passwords;
    @Autowired MfaService mfa;
    @Autowired MachineAuthService machineAuth;
    @Autowired HumanKeys humanKeys;
    @Autowired MockOtpDeliveryAdapter mockOtp;
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mvc;

    @Test
    void citizenRegistrationLoginBruteForceResetAndSessions() throws Exception {
        mockOtp.clear();
        String email = "citizen-" + UUID.randomUUID() + "@example.com";
        var reg = auth.registerCitizen(email, "StrongPass1234", "127.0.0.1", null);
        String otp = mockOtp.sent().getLast().otp();
        auth.verifyCitizenEmailAndActivate(reg.userId(), email, reg.otpChallengeId(), otp);

        var pair = auth.loginCitizenPassword(email, "StrongPass1234", true, "Browser");
        assertNotNull(pair.access);

        // Authenticated session listing via MockMvc works and updates activity
        mvc.perform(get("/api/v1/auth/sessions").header("Authorization", "Bearer " + pair.access))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        // Password change rejects wrong currentPassword and succeeds with correct currentPassword + revokes old JWT
        mvc.perform(post("/api/v1/auth/password/change").with(csrf())
                        .header("Authorization", "Bearer " + pair.access)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"WrongPass1234\",\"newPassword\":\"ChangedPass1234\"}"))
                .andExpect(status().isUnauthorized());

        mvc.perform(post("/api/v1/auth/password/change").with(csrf())
                        .header("Authorization", "Bearer " + pair.access)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"StrongPass1234\",\"newPassword\":\"ChangedPass1234\"}"))
                .andExpect(status().isOk());

        mvc.perform(get("/api/v1/auth/sessions").header("Authorization", "Bearer " + pair.access))
                .andExpect(status().isUnauthorized());

        var pair2 = auth.loginCitizenPassword(email, "ChangedPass1234", true, "Browser");
        pair = pair2;

        // 5 failed logins -> 429 lockout
        for (int i = 0; i < 5; i++) {
            assertThrows(BusinessException.class, () -> auth.loginCitizenPassword(email, "WrongPass1234", false, "Browser"));
        }
        BusinessException locked = assertThrows(BusinessException.class,
                () -> auth.loginCitizenPassword(email, "ChangedPass1234", false, "Browser"));
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, locked.status());

        // Forgot & single-use reset revokes old session
        String resetTok = auth.forgotPasswordEnumerationSafe(email);
        assertNotNull(resetTok);
        assertNull(auth.forgotPasswordEnumerationSafe("nobody-" + UUID.randomUUID() + "@example.com"));
        passwords.consumeResetTokenAndSetPassword(resetTok, "NewStrongPass99", false);
        assertThrows(BusinessException.class, () -> passwords.consumeResetTokenAndSetPassword(resetTok, "AnotherPass99", false));

        // Old access token is now rejected immediately
        mvc.perform(get("/api/v1/auth/sessions").header("Authorization", "Bearer " + pair.access))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void privilegedOfficerProvisioningMfaPasskeysGoogleAndMachineAuth() throws Exception {
        UUID muni = UUID.randomUUID();
        UUID dept = UUID.randomUUID();
        UUID sec = UUID.randomUUID();
        UUID ward = UUID.randomUUID();
        UUID adminActor = UUID.randomUUID();
        jdbc.update("insert into foundation.municipalities(id, code, name) values (?, ?, ?)", muni, "M-" + muni.toString().substring(0, 6).toUpperCase(), "Nanded");
        jdbc.update("insert into foundation.departments(id, municipality_id, code, name) values (?, ?, ?, ?)", dept, muni, "D-" + dept.toString().substring(0, 6).toUpperCase(), "Water");
        jdbc.update("insert into foundation.sub_departments(id, department_id, code, name) values (?, ?, ?, ?)", sec, dept, "S-" + sec.toString().substring(0, 6).toUpperCase(), "Supply");
        jdbc.update("insert into foundation.wards(id, municipality_id, code, name) values (?, ?, ?, ?)", ward, muni, "W1", "Ward 1");
        jdbc.update("insert into foundation.users(id, status) values (?, 'ACTIVE')", adminActor);

        String offEmail = "officer-" + UUID.randomUUID() + "@nanded.gov.in";
        String invite = auth.provisionOfficerOrAdmin(adminActor, offEmail, "OFFICER", muni, dept, sec, ward, "OFF-101");
        var actRes = auth.activateInvitedAccountWithMfa(invite, "OfficerStrong123", false);
        assertTrue(actRes.mfaEnrollmentRequired());
        assertNotNull(actRes.totpEnrollmentUri());
        UUID officerId = actRes.userId();

        // Mandatory MFA blocks login before confirming TOTP
        BusinessException mfaReq = assertThrows(BusinessException.class,
                () -> auth.loginPrivileged(offEmail, "OfficerStrong123", "000000", "Browser"));
        assertEquals(HttpStatus.FORBIDDEN, mfaReq.status());

        // Confirm initial TOTP without enrollment deadlock
        String uri = actRes.totpEnrollmentUri();
        String secret = uri.substring(uri.indexOf("secret=") + 7, uri.indexOf("&issuer="));
        String code = mfa.computeTotpForStep(secret, Instant.now().getEpochSecond() / 30L);
        auth.confirmInitialTotp(offEmail, "OfficerStrong123", code);
        var recovery = mfa.generateRecoveryCodes(officerId);
        assertEquals(10, recovery.size());

        // Login with single-use recovery code succeeds with MFA assurance; replay fails
        var offPair = auth.loginPrivileged(offEmail, "OfficerStrong123", recovery.getFirst(), "Browser");
        assertNotNull(offPair.access);
        assertThrows(BusinessException.class,
                () -> auth.loginPrivileged(offEmail, "OfficerStrong123", recovery.getFirst(), "Browser"));

        // WebAuthn / Passkey ECDSA registration + assertion
        var ecGen = KeyPairGenerator.getInstance("EC");
        ecGen.initialize(256);
        var ecKp = ecGen.generateKeyPair();
        String regChal = mfa.beginWebAuthnChallenge(officerId, "REGISTER");
        String credId = "cred-" + UUID.randomUUID();
        mfa.registerPasskey(officerId, regChal, "https://localhost", credId,
                Base64.getEncoder().encodeToString(ecKp.getPublic().getEncoded()), "ES256", "YubiKey");

        String assertChal = mfa.beginWebAuthnChallenge(officerId, "ASSERT");
        byte[] payload = ("assert-" + assertChal).getBytes(StandardCharsets.UTF_8);
        Signature sig = Signature.getInstance("SHA256withECDSA");
        sig.initSign(ecKp.getPrivate());
        sig.update(payload);
        assertEquals(officerId, mfa.verifyPasskeyAssertion(officerId, assertChal, "https://localhost", credId, payload, sig.sign(), 1L));
        assertThrows(BusinessException.class,
                () -> mfa.verifyPasskeyAssertion(officerId, assertChal, "https://localhost", credId, payload, new byte[] {1}, 2L));

        // Google OAuth PKCE authorization-code flow mocked with MockRestServiceServer
        String gUrl = auth.createGoogleAuthUrl();
        assertTrue(gUrl.contains("code_challenge="));
        assertTrue(gUrl.contains("nonce="));
        String state = gUrl.split("state=")[1].split("&")[0];
        String nonce = gUrl.split("nonce=")[1].split("&")[0];

        var rsaGen = KeyPairGenerator.getInstance("RSA");
        rsaGen.initialize(2048);
        var gKp = rsaGen.generateKeyPair();
        var idToken = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), new JWTClaimsSet.Builder()
                .issuer("https://accounts.google.com")
                .subject("google-sub-" + UUID.randomUUID())
                .audience("test-google-client")
                .claim("nonce", nonce)
                .claim("email", "google-" + UUID.randomUUID() + "@example.com")
                .claim("email_verified", true)
                .issueTime(new Date())
                .expirationTime(Date.from(Instant.now().plusSeconds(300)))
                .build());
        idToken.sign(new RSASSASigner((RSAPrivateKey) gKp.getPrivate()));

        var field = AuthService.class.getDeclaredField("oauthClient");
        field.setAccessible(true);
        var builder = org.springframework.web.client.RestClient.builder();
        var server = org.springframework.test.web.client.MockRestServiceServer.bindTo(builder).build();
        field.set(org.springframework.test.util.AopTestUtils.getTargetObject(auth), builder.build());
        server.expect(org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo("https://oauth2.googleapis.com/token"))
                .andRespond(org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess(
                        "{\"id_token\":\"" + idToken.serialize() + "\"}", MediaType.APPLICATION_JSON));

        mvc.perform(get("/api/v1/auth/oauth/google/callback").param("code", "auth-code-123").param("state", state))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accessToken").isNotEmpty());
        server.verify();

        // GURU Machine Token issuance & isolation from HumanKeys
        UUID svcId = UUID.randomUUID();
        String rawSecret = "guru-secret-" + UUID.randomUUID();
        jdbc.update("""
            insert into foundation.service_accounts(id, code, audience, status, secret_digest)
            values (?, 'GURU_V3_SVC', 'GURU_API', 'ACTIVE', ?)
            """, svcId, IdempotencyService.sha256(rawSecret));
        jdbc.update("""
            insert into foundation.service_permissions(service_id, audience, permission)
            values (?, 'GURU_API', 'ai:grievance:analyze')
            """, svcId);

        var mTok = machineAuth.issueToken("GURU_V3_SVC", rawSecret);
        assertEquals(300L, mTok.expiresInSeconds());
        assertNull(humanKeys.verify(mTok.accessToken(), Instant.now()));
        var svcActor = machineAuth.verifyMachineToken(mTok.accessToken(), Actor.Audience.GURU_API);
        assertNotNull(svcActor);
        assertTrue(svcActor.authorities().contains("ai:grievance:analyze"));

        // Guest session endpoint
        mvc.perform(post("/api/v1/auth/guest/session").with(csrf()).contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.guestToken").isNotEmpty());
    }
}
