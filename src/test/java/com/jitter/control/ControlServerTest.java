package com.jitter.control;

import com.jitter.core.Endpoint;
import com.jitter.core.ProxyManager;
import com.jitter.core.ProxySettings;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import static org.junit.jupiter.api.Assertions.*;

class ControlServerTest {
    private ProxyManager manager;
    private ControlServer server;

    @BeforeEach void setUp() throws Exception {
        manager = new ProxyManager(ProxySettings.defaults());
        server = new ControlServer(new Endpoint("127.0.0.1", 0), new CommandHandler(manager));
        server.start();
    }

    @AfterEach void tearDown() { server.stop(); manager.shutdown(); }

    @Test void pipelinedCommandsAreAnsweredInOrder() throws Exception {
        try (Socket s = new Socket("127.0.0.1", server.address().port())) {
            s.setSoTimeout(5_000);
            OutputStream out = s.getOutputStream();
            out.write("PING\r\nSTATS\r\nQUIT\r\n".getBytes(StandardCharsets.UTF_8));
            out.flush();
            BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
            assertEquals("OK PONG", in.readLine());
            assertEquals("END", in.readLine());
            assertEquals("OK", in.readLine());       // no proxies, so no data lines
            assertEquals("END", in.readLine());
            assertEquals("OK bye", in.readLine());
            assertEquals("END", in.readLine());
            assertNull(in.readLine());               // server closed after QUIT
        }
    }

    @Test void oversizedLineIsRejected() throws Exception {
        try (Socket s = new Socket("127.0.0.1", server.address().port())) {
            s.setSoTimeout(5_000);
            s.getOutputStream().write(("A".repeat(5_000) + "\n").getBytes(StandardCharsets.UTF_8));
            BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
            assertTrue(in.readLine().startsWith("ERR LINE_TOO_LONG"));
            assertEquals("END", in.readLine());
        }
    }
}
