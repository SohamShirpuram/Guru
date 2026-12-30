package com.janaseva.auth.rbac;

import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.*;
import java.nio.file.*;
import java.security.*;
import java.time.Instant;
import java.util.*;
import java.util.function.Consumer;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.env.MockEnvironment;
import static org.junit.jupiter.api.Assertions.*;

class HumanKeysTest {
    @TempDir Path dir;
    static KeyPair pair;
    HumanKeys keys;
    UUID user=UUID.randomUUID(), sid=UUID.randomUUID();
    Instant time=Instant.parse("2026-12-01T00:00:00Z");

    static KeyPair generate(int bits) throws Exception {
        var factory=KeyPairGenerator.getInstance("RSA");
        factory.initialize(bits);
        return factory.generateKeyPair();
    }

    @BeforeAll static void init() throws Exception { pair=generate(2048); }

    @BeforeEach void setup() throws Exception {
        Files.write(dir.resolve("active.pk8"),pair.getPrivate().getEncoded());
        keys=new HumanKeys("https://issuer.example",dir);
    }

    @Test void productionRequiresValidKeys() throws Exception {
        var env=new MockEnvironment();
        env.setActiveProfiles("prod");
        var config=new HumanKeys.Config();
        assertThrows(Exception.class,()->config.humanKeys(env));
        env.setProperty("JANA_PROD_KEYS",dir.toString());
        env.setProperty("JANA_JWT_ISSUER","https://issuer.example");
        assertEquals(keys.active,config.humanKeys(env).active);
        Files.write(dir.resolve("active.pk8"),generate(1024).getPrivate().getEncoded());
        assertThrows(GeneralSecurityException.class,()->config.humanKeys(env));
        Files.writeString(dir.resolve("active.pk8"),"invalid");
        assertThrows(GeneralSecurityException.class,()->config.humanKeys(env));
    }

    @Test void rotationAndRestart() throws Exception {
        String token=keys.sign(user,sid,time);
        assertEquals(sid,new HumanKeys("https://issuer.example",dir).verify(token,time).session());
        Files.write(dir.resolve("active.pk8"),generate(2048).getPrivate().getEncoded());
        var retired=new HumanKeys("https://issuer.example",dir);
        assertNull(retired.verify(token,time));
        Files.write(dir.resolve("prior.spki"),pair.getPublic().getEncoded());
        var rotated=new HumanKeys("https://issuer.example",dir);
        assertNotNull(rotated.verify(token,time.plusSeconds(899)));
        assertNull(rotated.verify(token,time.plusSeconds(900)));
        assertNotNull(rotated.verify(rotated.sign(user,sid,time),time));
    }

    private String signed(JWSAlgorithm algorithm,String kid,String type,PrivateKey signer,
                          Consumer<JWTClaimsSet.Builder> change) throws Exception {
        var claims=new JWTClaimsSet.Builder().issuer("https://issuer.example").audience(HumanKeys.AUDIENCE)
                .claim("sid",sid.toString()).subject(user.toString()).jwtID(UUID.randomUUID().toString())
                .issueTime(Date.from(time)).expirationTime(Date.from(time.plusSeconds(900)));
        change.accept(claims);
        var jwt=new SignedJWT(new JWSHeader.Builder(algorithm).keyID(kid).type(new JOSEObjectType(type)).build(),claims.build());
        jwt.sign(new RSASSASigner(signer));
        return jwt.serialize();
    }

    @Test void invalidSignaturesAndHeaders() throws Exception {
        assertNull(keys.verify(signed(JWSAlgorithm.RS512,keys.active,"at+jwt",pair.getPrivate(),b->{}),time));
        assertNull(keys.verify(signed(JWSAlgorithm.RS256,"other","at+jwt",pair.getPrivate(),b->{}),time));
        assertNull(keys.verify(signed(JWSAlgorithm.RS256,keys.active,"service",pair.getPrivate(),b->{}),time));
        assertNull(keys.verify(signed(JWSAlgorithm.RS256,keys.active,"at+jwt",generate(2048).getPrivate(),b->{}),time));
        String token=keys.sign(user,sid,time);
        int i=token.lastIndexOf('.')+1;
        assertNull(keys.verify(token.substring(0,i)+(token.charAt(i)=='A'?'B':'A')+token.substring(i+1),time));
        assertNull(keys.verify(new PlainJWT(new JWTClaimsSet.Builder().build()).serialize(),time));
        assertNull(keys.verify("invalid",time));
        assertNull(keys.verify("A".repeat(4097),time));
        assertNull(keys.verify(token,time.minusSeconds(6)));
        assertNotNull(keys.verify(token,time.minusSeconds(5)));
    }

    @Test void incorrectClaims() throws Exception {
        for (var change : List.<Consumer<JWTClaimsSet.Builder>>of(b->b.issuer("other"),b->b.audience("GURU_API"),
                b->b.audience(List.of(HumanKeys.AUDIENCE,"GURU_API")),b->b.subject("not-a-uuid"),
                b->b.expirationTime(Date.from(time.plusSeconds(901))),b->b.claim("roles","SUPER_ADMIN")))
            assertNull(keys.verify(signed(JWSAlgorithm.RS256,keys.active,"at+jwt",pair.getPrivate(),change),time));
        for (var claim : List.of("iss","sub","aud","iat","exp","sid","jti"))
            assertNull(keys.verify(signed(JWSAlgorithm.RS256,keys.active,"at+jwt",pair.getPrivate(),b->b.claim(claim,null)),time));
    }

    @Test void browserHeaders() {
        var pair=new HumanSessions.Pair(sid,"fixture","opaque",false);
        var headers=BrowserTokens.headers(pair);
        var cookie=headers.getFirst("Set-Cookie");
        for (String value: List.of("Secure","HttpOnly","SameSite=Strict","Path=/api/v1/auth"))
            assertTrue(cookie.contains(value));
        assertFalse(cookie.contains("Domain="));
        assertFalse(cookie.contains("Max-Age"));
        assertEquals("no-store",headers.getCacheControl());
        assertNull(headers.getFirst("Location"));
        assertTrue(BrowserTokens.headers(new HumanSessions.Pair(sid,"fixture","opaque",true))
                .getFirst("Set-Cookie").contains("Max-Age=2592000"));
        String deletion=BrowserTokens.headers(null).getFirst("Set-Cookie");
        assertTrue(deletion.contains("Max-Age=0") && deletion.contains("Path=/api/v1/auth"));
    }
}
