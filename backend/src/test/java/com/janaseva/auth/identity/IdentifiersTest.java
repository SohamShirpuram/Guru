package com.janaseva.auth.identity;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.*;

class IdentifiersTest {
    @Test void emails() {
        assertEquals("a.b+tag@example.org",Identifiers.email(" A.B+Tag@Example.ORG "));
        for (String value : new String[]{"x@a","x..x@example.org","a @example.org","a@-example.org","@a.com"})
            assertThrows(IllegalArgumentException.class, () -> Identifiers.email(value));
    }

    @Test void phones() {
        assertEquals("+919000000001",Identifiers.mobile("90000 00001"));
        assertEquals("+919000000001",Identifiers.mobile("+91-90000-00001"));
        assertEquals("+12025550123",Identifiers.mobile("+12025550123"));
        for (String value : new String[]{"011","1234567890","+910000000000","+00000000","+91abc","900--0000000"})
            assertThrows(IllegalArgumentException.class, () -> Identifiers.mobile(value));
    }

    @Test void noSecretSerialization() {
        var credential = new UserCredential();
        var invitation = new AccountInvitation();
        var service = new ServiceAccount();
        String marker = java.util.UUID.randomUUID().toString();
        credential.passwordHash = invitation.tokenDigest = service.secretDigest = marker;
        var mapper = JsonMapper.builder().build();
        for (Object value : new Object[]{credential,invitation,service}) {
            assertFalse(value.toString().contains(marker));
            assertFalse(mapper.writeValueAsString(value).contains(marker));
        }
    }
}
