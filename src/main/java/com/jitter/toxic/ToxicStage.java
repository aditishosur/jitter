package com.jitter.toxic;

import com.jitter.core.Chunk;
import java.io.IOException;

/** Per-connection, per-direction instance of a toxic. Used by exactly one writer thread. */
@FunctionalInterface
public interface ToxicStage {
    void process(Chunk chunk, Stage next) throws IOException, InterruptedException;

    ToxicStage PASS_THROUGH = (chunk, next) -> next.accept(chunk);
}
