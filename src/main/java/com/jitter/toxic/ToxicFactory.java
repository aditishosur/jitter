package com.jitter.toxic;

import com.jitter.core.Direction;

import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class ToxicFactory {
    public static final List<String> TYPES = List.of("latency", "bandwidth", "slicer", "timeout", "reset_peer");

    private ToxicFactory() {}

    public static Toxic create(String name, String type, Direction direction, double toxicity,
                               Map<String, String> attributes) {
        Attrs a = new Attrs(attributes);
        String t = type.toLowerCase(Locale.ROOT);
        Toxic toxic = switch (t) {
            case "latency" -> new LatencyToxic(name, direction, toxicity,
                    a.requireLong("latency", 0, 600_000), a.optLong("jitter", 0, 0, 600_000));
            case "bandwidth" -> new BandwidthToxic(name, direction, toxicity,
                    a.requireLong("rate", 1, 10_000_000));
            case "slicer" -> new SlicerToxic(name, direction, toxicity,
                    (int) a.optLong("average_size", 64, 1, 1_048_576),
                    (int) a.optLong("size_variation", 32, 0, 1_048_575),
                    a.optLong("delay", 0, 0, 1_000_000));
            case "timeout" -> new TimeoutToxic(name, direction, toxicity, a.optLong("timeout", 0, 0, 3_600_000));
            case "reset_peer" -> new ResetPeerToxic(name, direction, toxicity, a.optLong("timeout", 0, 0, 3_600_000));
            default -> throw new IllegalArgumentException(
                    "unknown toxic type '" + type + "' (valid: " + String.join(", ", TYPES) + ")");
        };
        a.rejectUnknown(t);
        return toxic;
    }
}
