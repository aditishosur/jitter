package com.jitter.util;

import java.io.Closeable;
import java.io.IOException;

public final class IO {
    private IO() {}

    public static void closeQuietly(Closeable c) {
        if (c == null) return;
        try { c.close(); } catch (IOException ignored) { /* already closing */ }
    }
}
