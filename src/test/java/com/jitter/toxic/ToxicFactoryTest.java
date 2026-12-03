package com.jitter.toxic;

import com.jitter.core.Direction;
import org.junit.jupiter.api.Test;

import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class ToxicFactoryTest {
    private static Toxic make(String type, Map<String, String> attrs) {
        return ToxicFactory.create("t1", type, Direction.DOWNSTREAM, 1.0, attrs);
    }

    @Test void latencyWithDefaults() {
        assertEquals("name=t1 type=latency direction=downstream toxicity=1.0 latency=100 jitter=0",
                make("latency", Map.of("latency", "100")).describe());
    }

    @Test void unknownTypeListsValidTypes() {
        var e = assertThrows(IllegalArgumentException.class, () -> make("lag", Map.of()));
        assertTrue(e.getMessage().contains("valid: latency"));
    }

    @Test void typoInAttributeIsRejected() {
        var e = assertThrows(IllegalArgumentException.class, () -> make("latency", Map.of("latency", "1", "jiter", "5")));
        assertTrue(e.getMessage().contains("unknown attribute 'jiter'"));
    }

    @Test void missingRequiredAttribute() {
        assertThrows(IllegalArgumentException.class, () -> make("bandwidth", Map.of()));
    }

    @Test void outOfRangeAndNonNumericValues() {
        assertThrows(IllegalArgumentException.class, () -> make("latency", Map.of("latency", "-1")));
        assertThrows(IllegalArgumentException.class, () -> make("latency", Map.of("latency", "abc")));
    }

    @Test void slicerVariationMustBeSmallerThanAverage() {
        assertThrows(IllegalArgumentException.class,
                () -> make("slicer", Map.of("average_size", "10", "size_variation", "10")));
    }

    @Test void badNameAndToxicity() {
        assertThrows(IllegalArgumentException.class,
                () -> ToxicFactory.create("bad name", "timeout", Direction.UPSTREAM, 1.0, Map.of()));
        assertThrows(IllegalArgumentException.class,
                () -> ToxicFactory.create("ok", "timeout", Direction.UPSTREAM, 1.5, Map.of()));
    }
}
