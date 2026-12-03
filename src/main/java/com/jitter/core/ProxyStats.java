package com.jitter.core;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.LongAdder;

public final class ProxyStats {
    private final AtomicInteger active = new AtomicInteger();
    private final LongAdder total = new LongAdder();
    private final LongAdder rejected = new LongAdder();
    private final LongAdder upstreamFailures = new LongAdder();
    private final LongAdder bytesUp = new LongAdder();
    private final LongAdder bytesDown = new LongAdder();

    void connectionOpened() { active.incrementAndGet(); total.increment(); }
    void connectionClosed() { active.decrementAndGet(); }
    void connectionRejected() { rejected.increment(); }
    void upstreamFailed() { upstreamFailures.increment(); }
    void addBytes(Direction d, long n) { (d == Direction.UPSTREAM ? bytesUp : bytesDown).add(n); }

    public int active() { return active.get(); }
    public long total() { return total.sum(); }
    public long rejected() { return rejected.sum(); }
    public long upstreamFailures() { return upstreamFailures.sum(); }
    public long bytesUp() { return bytesUp.sum(); }
    public long bytesDown() { return bytesDown.sum(); }
}
