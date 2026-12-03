package com.jitter.toxic;

import com.jitter.core.Direction;

import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

public final class SlicerToxic extends Toxic {
    private final int averageSize;
    private final int sizeVariation;
    private final long delayMicros;

    public SlicerToxic(String name, Direction direction, double toxicity,
                       int averageSize, int sizeVariation, long delayMicros) {
        super(name, direction, toxicity);
        if (sizeVariation >= averageSize) {
            throw new IllegalArgumentException("size_variation must be smaller than average_size");
        }
        this.averageSize = averageSize;
        this.sizeVariation = sizeVariation;
        this.delayMicros = delayMicros;
    }

    @Override public String type() { return "slicer"; }
    @Override public Map<String, String> attributes() {
        return ordered("average_size", averageSize, "size_variation", sizeVariation, "delay", delayMicros);
    }

    @Override public ToxicStage newStage(ToxicContext ctx) {
        return (chunk, next) -> {
            ThreadLocalRandom random = ThreadLocalRandom.current();
            int off = 0;
            while (off < chunk.length()) {
                int size = averageSize;
                if (sizeVariation > 0) size += random.nextInt(-sizeVariation, sizeVariation + 1);
                size = Math.max(1, Math.min(size, chunk.length() - off));
                next.accept(chunk.slice(off, size));          // each slice is written and flushed on its own
                off += size;
                if (delayMicros > 0 && off < chunk.length()) TimeUnit.MICROSECONDS.sleep(delayMicros);
            }
        };
    }
}
