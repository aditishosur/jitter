package com.jitter.toxic;

import com.jitter.core.Chunk;
import java.io.IOException;

/** The rest of the chain after one toxic: either the next toxic or the socket write. */
@FunctionalInterface
public interface Stage {
    void accept(Chunk chunk) throws IOException, InterruptedException;
}
