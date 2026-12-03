package com.jitter.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class EndpointTest {
    @Test void barePortUsesDefaultHost() {
        assertEquals(new Endpoint("127.0.0.1", 9000), Endpoint.parse("9000", "127.0.0.1"));
    }

    @Test void hostAndPort() {
        assertEquals(new Endpoint("localhost", 8000), Endpoint.parse("localhost:8000", null));
    }

    @Test void barePortWithoutDefaultHostIsRejected() {
        var e = assertThrows(IllegalArgumentException.class, () -> Endpoint.parse("8000", null));
        assertTrue(e.getMessage().contains("needs a host"));
    }

    @Test void nonNumericPortIsRejected() {
        var e = assertThrows(IllegalArgumentException.class, () -> Endpoint.parse("host:abc", null));
        assertTrue(e.getMessage().contains("bad port"));
    }

    @Test void portAbove65535IsRejected() {
        var e = assertThrows(IllegalArgumentException.class, () -> Endpoint.parse("host:70000", null));
        assertTrue(e.getMessage().contains("0..65535"));
    }
}
