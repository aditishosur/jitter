package com.jitter;

import com.jitter.core.Endpoint;
import com.jitter.core.ProxyServer;
import com.jitter.core.ProxySettings;

import java.util.concurrent.Executors;

/** Temporary entry point for Phase 1 and 2; replaced by the full CLI in Phase 3. */
public final class Main {
    public static void main(String[] args) throws Exception {
        // usage: java -cp target/classes com.jitter.Main 9000 localhost 8000
        Endpoint listen = new Endpoint("127.0.0.1", Integer.parseInt(args[0]));
        Endpoint upstream = new Endpoint(args[1], Integer.parseInt(args[2]));
        new ProxyServer("dev", listen, upstream, ProxySettings.defaults(),
                Executors.newSingleThreadScheduledExecutor()).start();
        // the non-daemon accept thread keeps the JVM alive
    }
}
