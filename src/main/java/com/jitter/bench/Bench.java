package com.jitter.bench;

import com.jitter.core.Endpoint;
import com.jitter.core.ProxyManager;
import com.jitter.core.ProxySettings;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;

/** usage: java -cp target/jitter.jar com.jitter.bench.Bench [megabytes=512] [pings=20000] */
public final class Bench {
    public static void main(String[] args) throws Exception {
        int megabytes = args.length > 0 ? Integer.parseInt(args[0]) : 512;
        int pings = args.length > 1 ? Integer.parseInt(args[1]) : 20_000;
        System.out.printf("Java %s, %d CPUs, max heap %d MB, %d MB per run, %d pings%n%n", Runtime.version(),
                Runtime.getRuntime().availableProcessors(), Runtime.getRuntime().maxMemory() >> 20, megabytes, pings);

        try (ServerSocket echo = server(Bench::echo); ServerSocket sink = server(Bench::sink)) {
            ProxyManager manager = new ProxyManager(ProxySettings.defaults());
            try {
                int echoVia = manager.add("bench-echo", new Endpoint("127.0.0.1", 0),
                        new Endpoint("127.0.0.1", echo.getLocalPort())).listenAddress().port();
                int sinkVia = manager.add("bench-sink", new Endpoint("127.0.0.1", 0),
                        new Endpoint("127.0.0.1", sink.getLocalPort())).listenAddress().port();

                throughput(sink.getLocalPort(), 64);   // warm-up runs, discarded
                throughput(sinkVia, 64);

                System.out.println("| Measurement | Direct | Through Jitter |");
                System.out.println("| --- | --- | --- |");
                row("Throughput, 1 client (MB/s, median of 3)",
                        median3(sink.getLocalPort(), megabytes), median3(sinkVia, megabytes));
                for (int clients : new int[] {10, 50, 100}) {
                    int each = Math.max(1, megabytes / clients);
                    row("Throughput, " + clients + " clients (MB/s total)",
                            parallel(sink.getLocalPort(), clients, each), parallel(sinkVia, clients, each));
                }
                long[] direct = latencies(echo.getLocalPort(), pings), via = latencies(echoVia, pings);
                for (double p : new double[] {50, 95, 99}) {
                    row("Round trip p" + (int) p + " (µs)", percentileMicros(direct, p), percentileMicros(via, p));
                }
            } finally {
                manager.shutdown();
            }
        }
    }

    private static ServerSocket server(Consumer<Socket> handler) throws IOException {
        ServerSocket ss = new ServerSocket(0, 200, InetAddress.getLoopbackAddress());
        Thread.ofVirtual().start(() -> {
            while (!ss.isClosed()) {
                try {
                    Socket s = ss.accept();
                    s.setTcpNoDelay(true);
                    Thread.ofVirtual().start(() -> handler.accept(s));
                } catch (IOException e) {
                    return;
                }
            }
        });
        return ss;
    }

    private static void echo(Socket s) {
        try (s) { s.getInputStream().transferTo(s.getOutputStream()); } catch (IOException ignored) { /* client left */ }
    }

    private static void sink(Socket s) {
        try (s) { s.getInputStream().transferTo(OutputStream.nullOutputStream()); } catch (IOException ignored) { /* client left */ }
    }

    /** Sends mb megabytes; the sink closes only after reading everything, so timing covers delivery. */
    private static double throughput(int port, int mb) throws IOException {
        byte[] block = new byte[64 * 1024];
        long total = (long) mb * 1024 * 1024;
        try (Socket s = new Socket("127.0.0.1", port)) {
            s.setTcpNoDelay(true);
            long t0 = System.nanoTime();
            OutputStream out = s.getOutputStream();
            for (long sent = 0; sent < total; sent += block.length) out.write(block);
            s.shutdownOutput();
            s.getInputStream().read();                  // -1 once the sink has finished and closed
            return (total / 1_048_576.0) / ((System.nanoTime() - t0) / 1e9);
        }
    }

    private static double median3(int port, int mb) throws IOException {
        double[] r = {throughput(port, mb), throughput(port, mb), throughput(port, mb)};
        Arrays.sort(r);
        return r[1];
    }

    private static double parallel(int port, int clients, int mbEach) throws Exception {
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            long t0 = System.nanoTime();
            List<Future<Double>> runs = new ArrayList<>();
            for (int i = 0; i < clients; i++) runs.add(pool.submit(() -> throughput(port, mbEach)));
            for (Future<Double> r : runs) r.get();
            return (double) clients * mbEach / ((System.nanoTime() - t0) / 1e9);
        }
    }

    private static long[] latencies(int port, int n) throws IOException {
        try (Socket s = new Socket("127.0.0.1", port)) {
            s.setTcpNoDelay(true);
            InputStream in = s.getInputStream();
            OutputStream out = s.getOutputStream();
            long[] samples = new long[n];
            for (int i = -2_000; i < n; i++) {             // the first 2000 round trips are warm-up
                long t0 = System.nanoTime();
                out.write(1);
                out.flush();
                if (in.read() != 1) throw new IOException("echo failed");
                if (i >= 0) samples[i] = System.nanoTime() - t0;
            }
            Arrays.sort(samples);
            return samples;
        }
    }

    private static double percentileMicros(long[] sorted, double p) {
        int index = (int) Math.ceil(p / 100.0 * sorted.length) - 1;
        return sorted[Math.max(0, index)] / 1_000.0;
    }

    private static void row(String label, double direct, double proxied) {
        System.out.printf("| %s | %.1f | %.1f |%n", label, direct, proxied);
    }
}
