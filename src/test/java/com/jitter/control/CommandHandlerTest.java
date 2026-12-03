package com.jitter.control;

import com.jitter.core.ProxyManager;
import com.jitter.core.ProxySettings;
import com.jitter.support.EchoServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class CommandHandlerTest {
    private ProxyManager manager;
    private CommandHandler h;
    private EchoServer echo;

    @BeforeEach void setUp() throws Exception {
        manager = new ProxyManager(ProxySettings.defaults());
        h = new CommandHandler(manager);
        echo = new EchoServer();
    }

    @AfterEach void tearDown() throws Exception { manager.shutdown(); echo.close(); }

    private void assertErr(String code, String command) {
        String status = h.handle(command).status();
        assertTrue(status.startsWith("ERR " + code), command + " -> " + status);
    }

    @Test void pingIsCaseInsensitive() {
        assertEquals("OK PONG\r\nEND\r\n", h.handle("ping").render());
    }

    @Test void unknownCommand() { assertErr("UNKNOWN_COMMAND", "FOO"); }

    @Test void proxyAndToxicLifecycle() {
        assertTrue(h.handle("PROXY ADD web 0 127.0.0.1:" + echo.port()).isOk());
        assertErr("ALREADY_EXISTS", "PROXY ADD web 0 127.0.0.1:" + echo.port());
        assertTrue(h.handle("TOXIC ADD web slow latency downstream latency=100").isOk());
        assertEquals(List.of("name=slow type=latency direction=downstream toxicity=1.0 latency=100 jitter=0"),
                h.handle("TOXIC LIST web").lines());
        assertErr("ALREADY_EXISTS", "TOXIC ADD web slow latency downstream latency=100");
        assertTrue(h.handle("TOXIC REMOVE web slow").isOk());
        assertErr("NOT_FOUND", "TOXIC REMOVE web slow");
        assertTrue(h.handle("PROXY REMOVE web").isOk());
        assertErr("NOT_FOUND", "PROXY REMOVE web");
    }

    @Test void badArguments() {
        assertTrue(h.handle("PROXY ADD web 0 127.0.0.1:" + echo.port()).isOk());
        assertErr("BAD_ARGS", "PROXY ADD");
        assertErr("NOT_FOUND", "TOXIC ADD nope x latency downstream latency=1");
        assertErr("BAD_ARGS", "TOXIC ADD web x latency sideways latency=1");
        assertErr("BAD_ARGS", "TOXIC ADD web x latency downstream latency=1 toxicity=2");
        assertErr("BAD_ARGS", "TOXIC ADD web x latency downstream latncy=1");
        assertErr("BAD_ARGS", "TOXIC ADD web x latency downstream latency");
    }

    @Test void resetRemovesAllToxics() {
        assertTrue(h.handle("PROXY ADD web 0 127.0.0.1:" + echo.port()).isOk());
        assertTrue(h.handle("TOXIC ADD web a timeout upstream").isOk());
        assertTrue(h.handle("RESET").isOk());
        assertTrue(h.handle("TOXIC LIST web").lines().isEmpty());
    }
}
