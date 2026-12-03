package com.jitter.toxic;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/** Typed access to key=value attributes; remembers which keys are valid for the type. */
final class Attrs {
    private final Map<String, String> values;
    private final Set<String> known = new LinkedHashSet<>();

    Attrs(Map<String, String> values) { this.values = values; }

    long requireLong(String key, long min, long max) {
        known.add(key);
        String v = values.get(key);
        if (v == null) throw new IllegalArgumentException("missing required attribute '" + key + "'");
        return parse(key, v, min, max);
    }

    long optLong(String key, long defaultValue, long min, long max) {
        known.add(key);
        String v = values.get(key);
        return v == null ? defaultValue : parse(key, v, min, max);
    }

    void rejectUnknown(String type) {
        for (String key : values.keySet()) {
            if (!known.contains(key)) {
                throw new IllegalArgumentException("unknown attribute '" + key + "' for " + type
                        + " (valid: " + String.join(", ", known) + ")");
            }
        }
    }

    private static long parse(String key, String v, long min, long max) {
        String expected = key + ": expected integer " + min + ".." + max + ", got '" + v + "'";
        long n;
        try { n = Long.parseLong(v); } catch (NumberFormatException e) { throw new IllegalArgumentException(expected); }
        if (n < min || n > max) throw new IllegalArgumentException(expected);
        return n;
    }
}
