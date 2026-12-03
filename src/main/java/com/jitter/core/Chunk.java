package com.jitter.core;

import java.util.Arrays;

/** A piece of the byte stream plus the moment it arrived. Never modify data after creation. */
public record Chunk(byte[] data, long receivedAtNanos) {
    public static final Chunk EOF = new Chunk(new byte[0], 0L);

    public boolean isEof() { return this == EOF; }
    public int length() { return data.length; }

    public Chunk slice(int offset, int length) {
        if (offset == 0 && length == data.length) return this;
        return new Chunk(Arrays.copyOfRange(data, offset, offset + length), receivedAtNanos);
    }
}
