package com.jitter.toxic;

import com.jitter.core.Direction;

import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

public final class LatencyToxic extends Toxic {
    private final long latencyMs;
    private final long jitterMs;

    public LatencyToxic(String name, Direction direction, double toxicity, long latencyMs, long jitterMs) {
        super(name, direction, toxicity);
        this.latencyMs = latencyMs;
        this.jitterMs = jitterMs;
    }

    @Override public String type() { return "latency"; }
    @Override public Map<String, String> attributes() { return ordered("latency", latencyMs, "jitter", jitterMs); }

    @Override public ToxicStage newStage(ToxicContext ctx) {
        return (chunk, next) -> {
            long delayMs = latencyMs;
            if (jitterMs > 0) delayMs += ThreadLocalRandom.current().nextLong(-jitterMs, jitterMs + 1);
            long dueNanos = chunk.receivedAtNanos() + TimeUnit.MILLISECONDS.toNanos(Math.max(0, delayMs));
            long waitNanos = dueNanos - System.nanoTime();   // time already spent in the queue counts
            if (waitNanos > 0) TimeUnit.NANOSECONDS.sleep(waitNanos);
            next.accept(chunk);
        };
    }
}
