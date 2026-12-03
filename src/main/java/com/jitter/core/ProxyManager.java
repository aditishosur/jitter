package com.jitter.core;

import java.io.IOException;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.locks.ReentrantLock;
import java.util.regex.Pattern;

public final class ProxyManager {
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_-]{1,32}");

    private final Map<String, ProxyServer> proxies = new ConcurrentHashMap<>();
    private final ReentrantLock lock = new ReentrantLock();   // not synchronized: callers are virtual threads
    private final ProxySettings settings;
    private final ScheduledExecutorService scheduler;

    public ProxyManager(ProxySettings settings) {
        this.settings = settings;
        this.scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "jitter-scheduler");
            t.setDaemon(true);
            return t;
        });
    }

    /**
     * @throws IllegalArgumentException bad name or upstream
     * @throws IllegalStateException    name already used
     * @throws IOException              cannot bind the listen address
     */
    public ProxyServer add(String name, Endpoint listen, Endpoint upstream) throws IOException {
        if (!NAME.matcher(name).matches()) {
            throw new IllegalArgumentException("proxy name must match [A-Za-z0-9_-]{1,32}, got '" + name + "'");
        }
        if (upstream.port() == 0) throw new IllegalArgumentException("upstream port must be 1..65535");
        lock.lock();
        try {
            if (proxies.containsKey(name)) throw new IllegalStateException("proxy '" + name + "' already exists");
            ProxyServer p = new ProxyServer(name, listen, upstream, settings, scheduler);
            p.start();                       // throws on bind failure; nothing is registered then
            proxies.put(name, p);
            return p;
        } finally {
            lock.unlock();
        }
    }

    public boolean remove(String name) {
        ProxyServer p = proxies.remove(name);
        if (p == null) return false;
        p.stop();
        return true;
    }

    public Optional<ProxyServer> get(String name) { return Optional.ofNullable(proxies.get(name)); }

    public List<ProxyServer> list() {
        return proxies.values().stream().sorted(Comparator.comparing(ProxyServer::name)).toList();
    }

    public void clearAllToxics() { proxies.values().forEach(p -> p.toxics().clear()); }

    public void shutdown() {
        proxies.values().forEach(ProxyServer::stop);
        proxies.clear();
        scheduler.shutdownNow();
    }
}
