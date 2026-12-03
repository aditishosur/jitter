package com.jitter.core;

import com.jitter.toxic.Toxic;
import com.jitter.toxic.ToxicContext;
import com.jitter.toxic.ToxicStage;
import com.jitter.util.Log;

import java.io.IOException;
import java.io.OutputStream;
import java.net.Socket;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;

final class PipeWriter implements Runnable {
    private final Connection conn;
    private final Direction direction;
    private final Socket to;
    private final BlockingQueue<Chunk> queue;
    private OutputStream out;

    // Owned by this writer thread only, so no locking. Keyed by identity (Toxic has no equals).
    private final Map<Toxic, ToxicStage> stages = new HashMap<>();
    private List<Toxic> lastToxics = List.of();

    PipeWriter(Connection conn, Direction direction, Socket to, BlockingQueue<Chunk> queue) {
        this.conn = conn;
        this.direction = direction;
        this.to = to;
        this.queue = queue;
    }

    @Override public void run() {
        try {
            out = to.getOutputStream();
            while (true) {
                Chunk chunk = queue.take();
                if (chunk.isEof()) {
                    to.shutdownOutput();        // half-close: send FIN, keep reading the other way
                    conn.directionFinished();
                    return;
                }
                forward(chunk);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException e) {
            if (!conn.isClosed()) {
                Log.debug("connection #%d: write failed: %s", conn.id(), e.getMessage());
                conn.close("write error: " + e.getMessage());
            }
        } catch (RuntimeException e) {
            Log.error("connection #%d: unexpected error in %s writer", e, conn.id(), direction.label());
            conn.close("internal error");
        }
    }

    private void forward(Chunk chunk) throws IOException, InterruptedException {
        List<Toxic> toxics = conn.proxy().toxics().forDirection(direction);   // lock-free snapshot
        if (toxics != lastToxics) {                    // the set changed since the last chunk
            stages.keySet().retainAll(toxics);         // forget stages of removed toxics
            lastToxics = toxics;
        }
        runChain(toxics, 0, chunk);
    }

    private void runChain(List<Toxic> toxics, int index, Chunk chunk) throws IOException, InterruptedException {
        if (conn.isClosed()) return;
        if (index == toxics.size()) {
            writeToSocket(chunk);
            return;
        }
        Toxic toxic = toxics.get(index);
        ToxicStage stage = stages.get(toxic);
        if (stage == null) {                           // first chunk since this toxic was added
            ToxicContext ctx = conn.toxicContext();
            stage = ctx.roll(toxic.toxicity()) ? toxic.newStage(ctx) : ToxicStage.PASS_THROUGH;
            stages.put(toxic, stage);
        }
        stage.process(chunk, next -> runChain(toxics, index + 1, next));
    }

    private void writeToSocket(Chunk chunk) throws IOException {
        out.write(chunk.data());
        out.flush();
        conn.proxy().stats().addBytes(direction, chunk.length());
    }
}
