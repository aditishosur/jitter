package com.jitter.toxic;

import com.jitter.core.Direction;
import java.util.Map;

public final class BandwidthToxic extends Toxic {
    private final long rateKbps;   // KB per second, 1 KB = 1024 bytes

    public BandwidthToxic(String name, Direction direction, double toxicity, long rateKbps) {
        super(name, direction, toxicity);
        this.rateKbps = rateKbps;
    }

    @Override public String type() { return "bandwidth"; }
    @Override public Map<String, String> attributes() { return ordered("rate", rateKbps); }

    @Override public ToxicStage newStage(ToxicContext ctx) {
        long bytesPerSecond = rateKbps * 1024L;
        TokenBucket bucket = new TokenBucket(bytesPerSecond, Math.max(1024L, bytesPerSecond / 10)); // 100 ms burst
        int maxSlice = (int) bucket.capacity();
        return (chunk, next) -> {
            for (int off = 0; off < chunk.length(); off += maxSlice) {
                int len = Math.min(maxSlice, chunk.length() - off);
                bucket.acquire(len);
                next.accept(chunk.slice(off, len));
            }
        };
    }
}
