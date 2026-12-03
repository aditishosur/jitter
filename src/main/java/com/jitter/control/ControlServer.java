package com.jitter.control;

import com.jitter.core.Endpoint;
import com.jitter.util.IO;
import com.jitter.util.Log;

import java.io.IOException;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;

public final class ControlServer {
    private static final int MAX_LINE = 4096;
    private static final int IDLE_TIMEOUT_MS = 300_000;

    private final Endpoint bind;
    private final CommandHandler handler;
    private volatile ServerSocket server;
    private volatile boolean running;

    public ControlServer(Endpoint bind, CommandHandler handler) {
        this.bind = bind;
        this.handler = handler;
    }

    public void start() throws IOException {
        ServerSocket ss = new ServerSocket();                  // socket()
        try {
            ss.setReuseAddress(true);
            ss.bind(bind.toSocketAddress(), 50);               // bind() + listen(backlog 50)
        } catch (IOException e) {
            IO.closeQuietly(ss);
            throw new IOException("cannot start control server on " + bind + ": " + e.getMessage(), e);
        }
        server = ss;
        running = true;
        Thread.ofPlatform().name("control-accept").start(this::acceptLoop);
        Log.info("control server listening on %s", address());
    }

    public Endpoint address() {
        ServerSocket ss = server;
        return ss == null ? bind : new Endpoint(bind.host(), ss.getLocalPort());
    }

    private void acceptLoop() {
        while (running) {
            try {
                Socket s = server.accept();                    // accept()
                Thread.ofVirtual().name("control-client").start(() -> serve(s));
            } catch (IOException e) {
                if (running) Log.error("control accept failed", e);
            }
        }
    }

    private void serve(Socket socket) {
        try (socket) {
            socket.setSoTimeout(IDLE_TIMEOUT_MS);
            LineReader in = new LineReader(socket.getInputStream(), MAX_LINE);
            OutputStream out = socket.getOutputStream();
            String line;
            while ((line = readLine(in, out)) != null) {
                if (line.isBlank()) continue;
                Response r = handler.handle(line);
                out.write(r.render().getBytes(StandardCharsets.UTF_8));
                out.flush();
                if (r.closeAfter()) return;
            }
        } catch (SocketTimeoutException e) {
            Log.debug("control client idle for %d ms, closing", IDLE_TIMEOUT_MS);
        } catch (IOException e) {
            Log.debug("control client error: %s", e.getMessage());
        }
    }

    /** Returns null (ending the session) after answering a too-long line. */
    private static String readLine(LineReader in, OutputStream out) throws IOException {
        try {
            return in.readLine();
        } catch (LineReader.LineTooLongException e) {
            Log.warn("control client sent an oversized line, closing");
            out.write(Response.error("LINE_TOO_LONG", e.getMessage()).render().getBytes(StandardCharsets.UTF_8));
            out.flush();
            return null;
        }
    }

    public void stop() {
        running = false;
        IO.closeQuietly(server);
    }
}
