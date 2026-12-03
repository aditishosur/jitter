package com.jitter.core;

import com.jitter.util.Log;

import java.io.IOException;
import java.io.OutputStream;
import java.net.Socket;
import java.util.concurrent.BlockingQueue;

final class PipeWriter implements Runnable {
    private final Connection conn;
    private final Direction direction;
    private final Socket to;
    private final BlockingQueue<Chunk> queue;
    private OutputStream out;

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
        writeToSocket(chunk);   // Phase 2 replaces this with the toxic chain
    }

    private void writeToSocket(Chunk chunk) throws IOException {
        out.write(chunk.data());
        out.flush();
        conn.proxy().stats().addBytes(direction, chunk.length());
    }
}
