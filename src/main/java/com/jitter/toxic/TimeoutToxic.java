package com.jitter.toxic;

import com.jitter.core.Direction;
import java.util.Map;

public final class TimeoutToxic extends Toxic {
    private final long timeoutMs;   // 0 = swallow data forever, never close

    public TimeoutToxic(String name, Direction direction, double toxicity, long timeoutMs) {
        super(name, direction, toxicity);
        this.timeoutMs = timeoutMs;
    }

    @Override public String type() { return "timeout"; }
    @Override public Map<String, String> attributes() { return ordered("timeout", timeoutMs); }

    @Override public ToxicStage newStage(ToxicContext ctx) {
        if (timeoutMs > 0) {
            ctx.schedule(this, timeoutMs, () -> ctx.connection().close("timeout toxic " + name()));
        }
        return (chunk, next) -> { /* drop: the peer never sees this data */ };
    }
}
