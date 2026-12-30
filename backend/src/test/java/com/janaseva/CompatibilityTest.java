package com.janaseva;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CompatibilityTest {
    record Probe(String value) {}
    @Test void json() {
        var mapper = JsonMapper.builder().build();
        var probe = new Probe("synthetic");
        assertEquals(probe, mapper.readValue(mapper.writeValueAsString(probe), Probe.class));
        assertThrows(tools.jackson.core.JacksonException.class, () -> mapper.readValue("{", Probe.class));
    }
    @Test void mockito() {
        var clock = mock(java.time.Clock.class);
        when(clock.millis()).thenReturn(42L);
        assertEquals(42L, clock.millis());
    }
}
