package com.jitter.toxic;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TokenBucketTest {
    private static final class FakeTime { long now; }

    private static TokenBucket bucket(FakeTime t, long rate, long capacity) {
        return new TokenBucket(rate, capacity, () -> t.now, nanos -> t.now += nanos);   // sleeping advances fake time
    }

    @Test void firstBurstIsFreeThenWaitsForRefill() throws Exception {
        FakeTime t = new FakeTime();
        TokenBucket b = bucket(t, 1_000, 100);
        b.acquire(100);
        assertEquals(0, t.now);
        b.acquire(100);                                 // 100 bytes at 1000 B/s = 0.1 s
        assertEquals(100_000_000.0, t.now, 1_000_000);
    }

    @Test void longRunRateMatchesConfiguredRate() throws Exception {
        FakeTime t = new FakeTime();
        TokenBucket b = bucket(t, 1_000, 100);
        for (int i = 0; i < 100; i++) b.acquire(50);    // 5000 bytes, first 100 free
        assertEquals(4.9e9, t.now, 1e7);
    }

    @Test void rejectsRequestLargerThanCapacity() {
        TokenBucket b = bucket(new FakeTime(), 1_000, 100);
        assertThrows(IllegalArgumentException.class, () -> b.acquire(101));
    }
}
