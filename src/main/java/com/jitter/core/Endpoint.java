package com.jitter.core;

import java.net.InetSocketAddress;
import java.util.Objects;

public record Endpoint(String host, int port) {
    public Endpoint {
        Objects.requireNonNull(host, "host");
        if (port < 0 || port > 65535) throw new IllegalArgumentException("port must be 0..65535, got " + port);
    }

    /** "9000" -> defaultHost:9000, "host:9000" -> host:9000. IPv6 literals are not supported in V1. */
    public static Endpoint parse(String text, String defaultHost) {
        if (text == null || text.isBlank()) throw new IllegalArgumentException("address is empty");
        String s = text.trim();
        int colon = s.lastIndexOf(':');
        String host = colon >= 0 ? s.substring(0, colon) : defaultHost;
        String portText = colon >= 0 ? s.substring(colon + 1) : s;
        if (host == null || host.isBlank()) {
            throw new IllegalArgumentException("address '" + text + "' needs a host, like localhost:8000");
        }
        try {
            return new Endpoint(host, Integer.parseInt(portText));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("bad port in '" + text + "'");
        }
    }

    public InetSocketAddress toSocketAddress() { return new InetSocketAddress(host, port); }

    @Override public String toString() { return host + ":" + port; }
}
