package com.jitter.toxic;

import com.jitter.core.Connection;

import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

/** Everything a toxic stage is allowed to touch. */
public final class ToxicContext {
    private final Connection connection;
    private final ToxicSet toxicSet;
    private final ScheduledExecutorService scheduler;

    public ToxicContext(Connection connection, ToxicSet toxicSet, ScheduledExecutorService scheduler) {
        this.connection = connection;
        this.toxicSet = toxicSet;
        this.scheduler = scheduler;
    }

    public Connection connection() { return connection; }

    public boolean roll(double probability) {
        return probability >= 1.0 || (probability > 0.0 && ThreadLocalRandom.current().nextDouble() < probability);
    }

    /** Runs action after delayMs, but only if the toxic is still installed and the connection still open. */
    public void schedule(Toxic owner, long delayMs, Runnable action) {
        scheduler.schedule(() -> {
            if (!connection.isClosed() && toxicSet.contains(owner)) action.run();
        }, delayMs, TimeUnit.MILLISECONDS);
    }
}
