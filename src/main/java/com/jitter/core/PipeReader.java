package com.jitter.core;

import com.jitter.util.Log;

import java.io.IOException;
import java.io.InputStream;
import java.net.Socket;
import java.util.Arrays;
import java.util.concurrent.BlockingQueue;

final class PipeReader implements Runnable {
    private final Connection conn;
    private final Socket from;
    private final BlockingQueue<Chunk> queue;

    PipeReader(Connection conn, Socket from, BlockingQueue<Chunk> queue) {
        this.conn = conn;
        this.from = from;
        this.queue = queue;
    }

    @Override public void run() {
        byte[] buffer = new byte[conn.proxy().settings().bufferSize()];
        try {
            InputStream in = from.getInputStream();
            int n;
            while ((n = in.read(buffer)) != -1) {          // -1 = peer sent FIN
                // Copy: the buffer is reused on the next read, the chunk lives on in the queue.
                queue.put(new Chunk(Arrays.copyOf(buffer, n), System.nanoTime()));
            }
            queue.put(Chunk.EOF);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();            // connection is closing
        } catch (IOException e) {
            if (!conn.isClosed()) {
                Log.debug("connection #%d: read failed: %s", conn.id(), e.getMessage());
                conn.close("read error: " + e.getMessage());
            }
        }
    }
}
