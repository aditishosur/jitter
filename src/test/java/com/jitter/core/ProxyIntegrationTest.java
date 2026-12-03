package com.jitter.core;

import com.jitter.support.EchoServer;
import com.jitter.support.TestClient;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class ProxyIntegrationTest {
    private static ScheduledExecutorService scheduler;
    private EchoServer echo;
    private ProxyServer proxy;

    @BeforeAll static void startScheduler() { scheduler = Executors.newSingleThreadScheduledExecutor(); }
    @AfterAll static void stopScheduler() { scheduler.shutdownNow(); }

    @BeforeEach void setUp() throws Exception {
        echo = new EchoServer();
        proxy = newProxy("test", echo.port(), ProxySettings.defaults());
    }

    @AfterEach void tearDown() throws Exception {
        proxy.stop();
        echo.close();
    }

    private static ProxyServer newProxy(String name, int upstreamPort, ProxySettings s) throws Exception {
        ProxyServer p = new ProxyServer(name, new Endpoint("127.0.0.1", 0), new Endpoint("127.0.0.1", upstreamPort), s, scheduler);
        p.start();
        return p;
    }

    private int port() { return proxy.listenAddress().port(); }

    @Test void passthroughPreservesBytesAndHalfClose() throws Exception {      // FR-2, FR-3
        byte[] data = TestClient.randomBytes(5 * 1024 * 1024, 1);
        assertArrayEquals(data, TestClient.roundTrip(port(), data));
        TestClient.waitUntil(() -> proxy.stats().active() == 0);
    }

    @Test void fiftyConcurrentClients() throws Exception {                       // NFR-3
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<Boolean>> results = new ArrayList<>();
            for (int i = 0; i < 50; i++) {
                byte[] data = TestClient.randomBytes(1024 * 1024, i);
                results.add(pool.submit(() -> Arrays.equals(data, TestClient.roundTrip(port(), data))));
            }
            for (Future<Boolean> r : results) assertTrue(r.get(60, TimeUnit.SECONDS));
        }
        TestClient.waitUntil(() -> proxy.stats().active() == 0);
        assertEquals(50, proxy.stats().total());
    }

    @Test void unreachableUpstreamClosesClient() throws Exception {             // FR-4
        int deadPort;
        try (ServerSocket tmp = new ServerSocket(0)) { deadPort = tmp.getLocalPort(); }
        ProxyServer p = newProxy("dead", deadPort, ProxySettings.defaults());
        try (Socket s = new Socket("127.0.0.1", p.listenAddress().port())) {
            s.setSoTimeout(5_000);
            assertEquals(-1, s.getInputStream().read());
        } finally {
            p.stop();
        }
        assertEquals(1, p.stats().upstreamFailures());
    }

    @SuppressWarnings("try")   // sockets a and b only occupy the two connection slots; the body never touches them
    @Test void extraClientsAreRejected() throws Exception {                     // FR-5
        ProxyServer p = newProxy("small", echo.port(), ProxySettings.defaults().withMaxConnections(2));
        int port = p.listenAddress().port();
        try (Socket a = new Socket("127.0.0.1", port); Socket b = new Socket("127.0.0.1", port)) {
            TestClient.waitUntil(() -> p.stats().active() == 2);
            try (Socket c = new Socket("127.0.0.1", port)) {
                c.setSoTimeout(5_000);
                assertEquals(-1, c.getInputStream().read());
            }
            assertEquals(1, p.stats().rejected());
        } finally {
            p.stop();
        }
    }
}
