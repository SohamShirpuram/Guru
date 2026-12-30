package com.janaseva.auth.rbac;

import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.*;
import com.nimbusds.jwt.*;
import java.nio.file.*;
import java.security.*;
import java.security.interfaces.*;
import java.security.spec.*;
import java.time.*;
import java.util.*;
import org.springframework.context.annotation.*;
import org.springframework.core.env.Environment;

final class HumanKeys {
    static final String AUDIENCE = "janaseva-human-api";
    static final String TYPE = "at+jwt";
    record Claims(UUID user, UUID session, String kid) {}
    private final String issuer;
    private final RSAPrivateCrtKey privateKey;
    private final Map<String,RSAPublicKey> trusted = new HashMap<>();
    final String active;

    @Configuration(proxyBeanMethods=false)
    static class Config {
        @Bean Clock sessionClock() { return Clock.systemUTC(); }

        @Bean HumanKeys humanKeys(Environment env) throws Exception {
            String profile = String.join(",",env.getActiveProfiles());
            String var = switch (profile) {
                case "test" -> "JANA_TEST_KEYS";
                case "dev" -> "JANA_DEV_KEYS";
                default -> "JANA_PROD_KEYS";
            };
            boolean prod = var.equals("JANA_PROD_KEYS");
            String dir = prod ? env.getRequiredProperty(var) : env.getProperty(var);
            String issuer = prod ? env.getRequiredProperty("JANA_JWT_ISSUER") : "https://" + profile + ".invalid";
            if (!issuer.matches("https://[a-zA-Z0-9.-]+") || prod && dir.isBlank())
                throw new IllegalStateException("Invalid JWT configuration");
            return new HumanKeys(issuer,dir==null ? null : Path.of(dir));
        }
    }

    HumanKeys(String issuer, Path dir) throws Exception {
        this.issuer = issuer;
        if (dir==null) { privateKey=null; active=null; return; }
        var factory = KeyFactory.getInstance("RSA");
        privateKey = (RSAPrivateCrtKey) factory.generatePrivate(
                new PKCS8EncodedKeySpec(Files.readAllBytes(dir.resolve("active.pk8"))));
        active = add((RSAPublicKey) factory.generatePublic(
                new RSAPublicKeySpec(privateKey.getModulus(),privateKey.getPublicExponent())));
        try (var files = Files.newDirectoryStream(dir,"*.spki")) {
            for (Path path : files)
                add((RSAPublicKey) factory.generatePublic(new X509EncodedKeySpec(Files.readAllBytes(path))));
        }
        var probe = new RSASSASigner(privateKey);
        var header = new JWSHeader(JWSAlgorithm.RS256);
        byte[] challenge = new byte[32];
        new SecureRandom().nextBytes(challenge);
        if (!new RSASSAVerifier(trusted.get(active)).verify(header,challenge,probe.sign(header,challenge)))
            throw new GeneralSecurityException("Invalid key pair");
    }

    private String add(RSAPublicKey key) throws Exception {
        String kid = Base64.getUrlEncoder().withoutPadding().encodeToString(
                MessageDigest.getInstance("SHA-256").digest(key.getEncoded()));
        if (key.getModulus().bitLength()<2048 || trusted.putIfAbsent(kid,key)!=null)
            throw new GeneralSecurityException("Invalid signing registry");
        return kid;
    }

    String sign(UUID user, UUID session, Instant now) {
        if (active==null) throw new IllegalStateException("Signing disabled");
        try {
            var jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(active)
                    .type(new JOSEObjectType(TYPE)).build(),
                    new JWTClaimsSet.Builder().issuer(issuer).subject(user.toString()).audience(AUDIENCE)
                    .issueTime(Date.from(now)).expirationTime(Date.from(now.plusSeconds(900)))
                    .jwtID(UUID.randomUUID().toString()).claim("sid",session.toString()).build());
            jwt.sign(new RSASSASigner(privateKey));
            return jwt.serialize();
        } catch (JOSEException failure) { throw new IllegalStateException("Signing failed"); }
    }

    Claims verify(String token, Instant now) {
        try {
            if (token==null || token.length()>4096 || !token.matches("[A-Za-z0-9_-]+[.][A-Za-z0-9_-]+[.][A-Za-z0-9_-]+"))
                return null;
            var jwt = SignedJWT.parse(token);
            var h = jwt.getHeader();
            var key = trusted.get(h.getKeyID());
            if (key==null || !JWSAlgorithm.RS256.equals(h.getAlgorithm()) || !new JOSEObjectType(TYPE).equals(h.getType())
                    || !h.getIncludedParams().equals(Set.of("alg","kid","typ"))
                    || !jwt.verify(new RSASSAVerifier(key))) return null;
            var c = jwt.getJWTClaimsSet();
            Instant iat = c.getIssueTime().toInstant(), exp = c.getExpirationTime().toInstant();
            if (!issuer.equals(c.getIssuer()) || !List.of(AUDIENCE).equals(c.getAudience())
                    || !c.getClaims().keySet().equals(Set.of("iss","sub","aud","iat","exp","jti","sid"))
                    || !exp.equals(iat.plusSeconds(900)) || iat.isAfter(now.plusSeconds(5)) || !now.isBefore(exp))
                return null;
            uuid(c.getJWTID());
            return new Claims(uuid(c.getSubject()),uuid(c.getStringClaim("sid")),h.getKeyID());
        } catch (Exception invalid) { return null; }
    }

    private static UUID uuid(String value) {
        UUID id = UUID.fromString(value);
        if (!id.toString().equals(value)) throw new IllegalArgumentException();
        return id;
    }
}
