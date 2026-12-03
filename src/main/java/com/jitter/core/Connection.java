package com.jitter.core;

import com.jitter.toxic.ToxicContext;
import com.jitter.util.IO;

import java.io.IOException;
import java.net.Socket;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

public final class Connection {
    private final long id;
    private final Socket client;
    private final Socket upstream;
    private final ProxyServer proxy;
    private final AtomicBoolean closed = new AtomicBoolean();
    private final AtomicInteger finishedDirections = new AtomicInteger();
    private final List<Thread> threads = new CopyOnWriteArrayList<>();
    private final ToxicContext toxicContext;

    Connection(long id, Socket client, Socket upstream, ProxyServer proxy) {
        this.id = id;
        this.client = client;
        this.upstream = upstream;
        this.proxy = proxy;
        this.toxicContext = new ToxicContext(this, proxy.toxics(), proxy.scheduler());
    }

    void start() {
        startDirection(Direction.UPSTREAM, client, upstream);
        startDirection(Direction.DOWNSTREAM, upstream, client);
    }

    private void startDirection(Direction d, Socket from, Socket to) {
        BlockingQueue<Chunk> queue = new ArrayBlockingQueue<>(proxy.settings().queueCapacity());
        String base = proxy.name() + "#" + id + "-" + d.label();
        threads.add(Thread.ofVirtual().name(base + "-read").start(new PipeReader(this, from, queue)));
        threads.add(Thread.ofVirtual().name(base + "-write").start(new PipeWriter(this, d, to, queue)));
    }

    /** A writer delivered EOF (FIN). When both directions are done, the connection is over. */
    void directionFinished() {
        if (finishedDirections.incrementAndGet() == 2) close("both sides finished");
    }

    /** Idempotent: only the first call does anything. */
    public void close(String reason) {
        if (!closed.compareAndSet(false, true)) return;
        IO.closeQuietly(client);     // unblocks threads stuck in read()/write()
        IO.closeQuietly(upstream);
        for (Thread t : threads) {
            if (t != Thread.currentThread()) t.interrupt();   // unblocks take()/put()/sleep()
        }
        proxy.connectionClosed(this, reason);
    }

    /** Abortive close: SO_LINGER=0 makes close() send RST instead of FIN. */
    public void reset(String reason) {
        if (closed.get()) return;
        try { client.setSoLinger(true, 0); } catch (IOException ignored) { /* socket already broken */ }
        try { upstream.setSoLinger(true, 0); } catch (IOException ignored) { /* socket already broken */ }
        close(reason);
    }

    public boolean isClosed() { return closed.get(); }
    public long id() { return id; }
    public ProxyServer proxy() { return proxy; }
    public ToxicContext toxicContext() { return toxicContext; }
}
