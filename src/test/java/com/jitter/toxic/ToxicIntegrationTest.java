package com.jitter.toxic;

import com.jitter.core.Direction;
import com.jitter.core.Endpoint;
import com.jitter.core.ProxyServer;
import com.jitter.core.ProxySettings;
import com.jitter.support.EchoServer;
import com.jitter.support.TestClient;
import org.junit.jupiter.api.*;

import java.io.IOException;
import java.net.Socket;
import java.net.SocketException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;

import static org.junit.jupiter.api.Assertions.*;

class ToxicIntegrationTest {
    private static ScheduledExecutorService scheduler;
    private EchoServer echo;
    private ProxyServer proxy;

    @BeforeAll static void startScheduler() { scheduler = Executors.newSingleThreadScheduledExecutor(); }
    @AfterAll static void stopScheduler() { scheduler.shutdownNow(); }

    @BeforeEach void setUp() throws Exception {
        echo = new EchoServer();
        proxy = new ProxyServer("t", new Endpoint("127.0.0.1", 0), new Endpoint("127.0.0.1", echo.port()),
                ProxySettings.defaults(), scheduler);
        proxy.start();
    }

    @AfterEach void tearDown() throws Exception { proxy.stop(); echo.close(); }

    private void add(String name, String type, String direction, double toxicity, String... kv) {
        Map<String, String> attrs = new LinkedHashMap<>();
        for (String pair : kv) { String[] p = pair.split("=", 2); attrs.put(p[0], p[1]); }
        assertTrue(proxy.toxics().add(ToxicFactory.create(name, type, Direction.parse(direction), toxicity, attrs)));
    }

    private Socket connect() throws IOException {
        Socket s = new Socket("127.0.0.1", proxy.listenAddress().port());
        s.setSoTimeout(5_000);
        return s;
    }

    /** One byte out, one byte back; returns the round trip in ms. */
    private static long pingMs(Socket s) throws IOException {
        long t0 = System.nanoTime();
        s.getOutputStream().write(7);
        s.getOutputStream().flush();
        assertEquals(7, s.getInputStream().read());
        return (System.nanoTime() - t0) / 1_000_000;
    }

    @Test void latencyAddsDelay() throws Exception {                                  // FR-7
        add("slow", "latency", "downstream", 1.0, "latency=200");
        try (Socket s = connect()) {
            long ms = pingMs(s);
            assertTrue(ms >= 190 && ms < 1_000, "round trip was " + ms + " ms");
        }
    }

    @Test void toxicsChangeOnAnOpenConnection() throws Exception {                    // FR-6
        try (Socket s = connect()) {
            assertTrue(pingMs(s) < 150);
            add("slow", "latency", "downstream", 1.0, "latency=300");
            assertTrue(pingMs(s) >= 290);
            assertTrue(proxy.toxics().remove("slow"));
            assertTrue(pingMs(s) < 150);
        }
    }

    @Test void toxicityZeroNeverApplies() throws Exception {                          // FR-12
        add("never", "latency", "downstream", 0.0, "latency=500");
        try (Socket s = connect()) { assertTrue(pingMs(s) < 200); }
    }

    @Test void bandwidthLimitsThroughput() throws Exception {                         // FR-8
        add("thin", "bandwidth", "downstream", 1.0, "rate=64");
        byte[] data = TestClient.randomBytes(128 * 1024, 3);
        long t0 = System.nanoTime();
        assertArrayEquals(data, TestClient.roundTrip(proxy.listenAddress().port(), data));
        double seconds = (System.nanoTime() - t0) / 1e9;
        assertTrue(seconds >= 1.5 && seconds < 5.0, "took " + seconds + " s");       // expected about 1.9 s
    }

    @Test void slicerKeepsBytesIntact() throws Exception {                            // FR-9
        add("up", "slicer", "upstream", 1.0, "average_size=10", "size_variation=5");
        add("down", "slicer", "downstream", 1.0, "average_size=10", "size_variation=5");
        byte[] data = TestClient.randomBytes(64 * 1024, 4);
        assertArrayEquals(data, TestClient.roundTrip(proxy.listenAddress().port(), data));
    }

    @Test void timeoutClosesConnectionAfterDelay() throws Exception {                  // FR-10
        add("hang", "timeout", "upstream", 1.0, "timeout=300");
        try (Socket s = connect()) {
            long t0 = System.nanoTime();
            s.getOutputStream().write(1);
            assertEquals(-1, s.getInputStream().read());       // nothing echoed, then FIN
            assertTrue((System.nanoTime() - t0) / 1_000_000 >= 290);
        }
    }

    @Test void resetPeerSendsRst() throws Exception {                                 // FR-11
        add("crash", "reset_peer", "upstream", 1.0, "timeout=0");
        try (Socket s = connect()) {
            s.getOutputStream().write(1);
            // SocketException ("Connection reset"), not just IOException: a read timeout must not pass.
            assertThrows(SocketException.class, () -> s.getInputStream().read());
        }
    }
}
