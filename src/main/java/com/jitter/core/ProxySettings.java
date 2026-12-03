package com.jitter.core;

public record ProxySettings(int bufferSize, int queueCapacity, int maxConnections, int connectTimeoutMs) {
    public ProxySettings {
        if (bufferSize < 1024 || bufferSize > 1_048_576) throw new IllegalArgumentException("buffer size must be 1024..1048576");
        if (queueCapacity < 1) throw new IllegalArgumentException("queue capacity must be >= 1");
        if (maxConnections < 1) throw new IllegalArgumentException("max connections must be >= 1");
        if (connectTimeoutMs < 1) throw new IllegalArgumentException("connect timeout must be >= 1 ms");
    }

    public static ProxySettings defaults() { return new ProxySettings(16_384, 64, 256, 5_000); }

    public ProxySettings withMaxConnections(int n) {
        return new ProxySettings(bufferSize, queueCapacity, n, connectTimeoutMs);
    }
}
