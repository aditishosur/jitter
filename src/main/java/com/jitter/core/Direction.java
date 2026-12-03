package com.jitter.core;

import java.util.Locale;

public enum Direction {
    UPSTREAM,    // client -> server
    DOWNSTREAM;  // server -> client

    public static Direction parse(String s) {
        return switch (s.toLowerCase(Locale.ROOT)) {
            case "upstream" -> UPSTREAM;
            case "downstream" -> DOWNSTREAM;
            default -> throw new IllegalArgumentException(
                    "direction must be 'upstream' or 'downstream', got '" + s + "'");
        };
    }

    public String label() { return name().toLowerCase(Locale.ROOT); }
}
