package com.jitter.core;

import com.jitter.toxic.ToxicSet;
import com.jitter.util.IO;
import com.jitter.util.Log;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicLong;

public final class ProxyServer {
    private static final int BACKLOG = 128;

    private final String name;
    private final Endpoint requestedListen;
    private final Endpoint upstream;
    private final ProxySettings settings;
    private final ProxyStats stats = new ProxyStats();
    private final ToxicSet toxics = new ToxicSet();
    private final ScheduledExecutorService scheduler;   // shared by all proxies, for timeout/reset timers
    private final Set<Connection> connections = ConcurrentHashMap.newKeySet();
    private final Semaphore permits;
    private final AtomicLong nextConnectionId = new AtomicLong();
    private volatile ServerSocket serverSocket;
    private volatile boolean running;

    public ProxyServer(String name, Endpoint listen, Endpoint upstream, ProxySettings settings,
                       ScheduledExecutorService scheduler) {
        this.name = name;
        this.requestedListen = listen;
        this.upstream = upstream;
        this.settings = settings;
        this.permits = new Semaphore(settings.maxConnections());
        this.scheduler = scheduler;
    }

    public void start() throws IOException {
        ServerSocket ss = new ServerSocket();
        try {
            ss.setReuseAddress(true);   // allow quick restart while old sockets sit in TIME_WAIT
            ss.bind(requestedListen.toSocketAddress(), BACKLOG);
        } catch (IOException e) {
            IO.closeQuietly(ss);
            throw e;
        }
        serverSocket = ss;
        running = true;
        Thread.ofPlatform().name("accept-" + name).start(this::acceptLoop);
        Log.info("proxy %s listening on %s -> %s", name, listenAddress(), upstream);
    }

    private void acceptLoop() {
        while (running) {
            Socket client;
            try {
                client = serverSocket.accept();
            } catch (IOException e) {
                if (!running) return;                  // stop() closed the socket: normal exit
                Log.error("proxy %s: accept failed", e, name);
                sleepQuietly(100);                     // avoid a hot loop on persistent errors
                continue;
            }
            if (!permits.tryAcquire()) {
                stats.connectionRejected();
                Log.warn("proxy %s: max connections (%d) reached, rejecting %s",
                        name, settings.maxConnections(), client.getRemoteSocketAddress());
                IO.closeQuietly(client);
                continue;
            }
            Thread.ofVirtual().name("setup-" + name).start(() -> setUp(client));
        }
    }

    private void setUp(Socket client) {
        Socket up = new Socket();
        try {
            up.connect(upstream.toSocketAddress(), settings.connectTimeoutMs());
            configure(client);
            configure(up);
        } catch (IOException e) {
            stats.upstreamFailed();
            Log.warn("proxy %s: cannot reach upstream %s (%s), closing client", name, upstream, e.getMessage());
            IO.closeQuietly(up);
            IO.closeQuietly(client);
            permits.release();
            return;
        }
        Connection c = new Connection(nextConnectionId.incrementAndGet(), client, up, this);
        connections.add(c);
        stats.connectionOpened();
        if (!running) { c.close("proxy stopped"); return; }
        Log.debug("proxy %s: connection #%d from %s", name, c.id(), client.getRemoteSocketAddress());
        c.start();
    }

    private static void configure(Socket s) throws SocketException {
        s.setTcpNoDelay(true);   // disable Nagle: send small writes immediately
        s.setKeepAlive(true);
    }

    /** Called exactly once per connection by Connection.close(). */
    void connectionClosed(Connection c, String reason) {
        if (connections.remove(c)) {
            stats.connectionClosed();
            permits.release();
            Log.debug("proxy %s: connection #%d closed (%s)", name, c.id(), reason);
        }
    }

    public void stop() {
        running = false;
        IO.closeQuietly(serverSocket);
        for (Connection c : connections) c.close("proxy stopped");
        Log.info("proxy %s stopped", name);
    }

    public Endpoint listenAddress() {
        ServerSocket ss = serverSocket;
        return ss == null ? requestedListen : new Endpoint(requestedListen.host(), ss.getLocalPort());
    }

    public String name() { return name; }
    public Endpoint upstream() { return upstream; }
    public ProxySettings settings() { return settings; }
    public ProxyStats stats() { return stats; }
    public ToxicSet toxics() { return toxics; }
    ScheduledExecutorService scheduler() { return scheduler; }

    private static void sleepQuietly(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }
}
