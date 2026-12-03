package com.jitter.toxic;

import com.jitter.core.Direction;
import java.util.Map;

public final class ResetPeerToxic extends Toxic {
    private final long timeoutMs;   // 0 = reset on the first chunk

    public ResetPeerToxic(String name, Direction direction, double toxicity, long timeoutMs) {
        super(name, direction, toxicity);
        this.timeoutMs = timeoutMs;
    }

    @Override public String type() { return "reset_peer"; }
    @Override public Map<String, String> attributes() { return ordered("timeout", timeoutMs); }

    @Override public ToxicStage newStage(ToxicContext ctx) {
        String reason = "reset_peer toxic " + name();
        if (timeoutMs == 0) {
            return (chunk, next) -> ctx.connection().reset(reason);   // chunk is dropped
        }
        ctx.schedule(this, timeoutMs, () -> ctx.connection().reset(reason));
        return ToxicStage.PASS_THROUGH;
    }
}
