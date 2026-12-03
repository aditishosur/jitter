package com.jitter.cli;

import com.jitter.control.CommandHandler;
import com.jitter.control.ControlServer;
import com.jitter.core.Endpoint;
import com.jitter.core.ProxyManager;
import com.jitter.core.ProxySettings;
import com.jitter.util.Log;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;

public final class StartCommand {
    private StartCommand() {}

    public static int run(String[] argv) {
        Endpoint control = new Endpoint("127.0.0.1", 9474);
        List<String> proxySpecs = new ArrayList<>();
        int maxConnections = 256, bufferSize = 16_384, connectTimeout = 5_000;

        Args args = new Args(argv);
        while (args.hasNext()) {
            String flag = args.next();
            switch (flag) {
                case "--proxy" -> proxySpecs.add(args.value(flag));
                case "--control" -> control = Endpoint.parse(args.value(flag), "127.0.0.1");
                case "--max-connections" -> maxConnections = args.intValue(flag);
                case "--buffer-size" -> bufferSize = args.intValue(flag);
                case "--connect-timeout" -> connectTimeout = args.intValue(flag);
                case "--verbose" -> Log.setVerbose(true);
                default -> throw new UsageException("unknown option '" + flag + "'");
            }
        }

        ProxyManager manager = new ProxyManager(new ProxySettings(bufferSize, 64, maxConnections, connectTimeout));
        ControlServer controlServer = new ControlServer(control, new CommandHandler(manager));
        try {
            controlServer.start();
            for (String spec : proxySpecs) {
                String[] p = spec.split(",");
                if (p.length != 3) throw new UsageException("--proxy expects NAME,LISTEN,UPSTREAM, got '" + spec + "'");
                manager.add(p[0], Endpoint.parse(p[1], "127.0.0.1"), Endpoint.parse(p[2], null));
            }
        } catch (IOException | IllegalStateException e) {
            Log.error("startup failed: %s", null, e.getMessage());
            controlServer.stop();
            manager.shutdown();
            return 1;
        }

        if (!control.host().equals("127.0.0.1") && !control.host().equals("localhost")) {
            Log.warn("control port %s is reachable from the network: anyone who can connect can change your proxies", control);
        }

        CountDownLatch stopped = new CountDownLatch(1);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            Log.info("shutting down");
            controlServer.stop();
            manager.shutdown();
            stopped.countDown();
        }, "shutdown"));
        Log.info("ready. Control with: java -jar jitter.jar ctl HELP. Press Ctrl-C to stop.");
        try {
            stopped.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return 0;
    }
}
