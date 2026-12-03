package com.jitter.support;

import java.io.IOException;
import java.io.OutputStream;
import java.net.Socket;
import java.util.Random;
import java.util.function.BooleanSupplier;

public final class TestClient {
    private TestClient() {}

    /** Writes data on a separate thread (to avoid deadlock), half-closes, returns all bytes received. */
    public static byte[] roundTrip(int port, byte[] data) throws Exception {
        try (Socket s = new Socket("127.0.0.1", port)) {
            s.setSoTimeout(30_000);
            Thread writer = Thread.ofVirtual().start(() -> {
                try {
                    OutputStream out = s.getOutputStream();
                    out.write(data);
                    out.flush();
                    s.shutdownOutput();
                } catch (IOException ignored) { /* the reader side will report the failure */ }
            });
            byte[] received = s.getInputStream().readAllBytes();
            writer.join();
            return received;
        }
    }

    public static byte[] randomBytes(int n, long seed) {
        byte[] b = new byte[n];
        new Random(seed).nextBytes(b);
        return b;
    }

    public static void waitUntil(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 5_000;
        while (!condition.getAsBoolean()) {
            if (System.currentTimeMillis() > deadline) throw new AssertionError("condition not met within 5 s");
            Thread.sleep(20);
        }
    }
}
