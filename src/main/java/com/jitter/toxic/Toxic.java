package com.jitter.toxic;

import com.jitter.core.Direction;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/** Immutable configuration. Does NOT override equals/hashCode: identity matters (see PipeWriter). */
public abstract class Toxic {
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_-]{1,32}");

    private final String name;
    private final Direction direction;
    private final double toxicity;

    protected Toxic(String name, Direction direction, double toxicity) {
        if (name == null || !NAME.matcher(name).matches()) {
            throw new IllegalArgumentException("toxic name must match [A-Za-z0-9_-]{1,32}, got '" + name + "'");
        }
        if (!(toxicity >= 0.0 && toxicity <= 1.0)) {   // also rejects NaN
            throw new IllegalArgumentException("toxicity must be 0.0..1.0, got " + toxicity);
        }
        this.name = name;
        this.direction = direction;
        this.toxicity = toxicity;
    }

    public final String name() { return name; }
    public final Direction direction() { return direction; }
    public final double toxicity() { return toxicity; }

    public abstract String type();
    public abstract Map<String, String> attributes();
    public abstract ToxicStage newStage(ToxicContext ctx);

    /** One protocol data line, e.g. "name=slow type=latency direction=downstream toxicity=1.0 latency=300 jitter=0". */
    public final String describe() {
        StringBuilder sb = new StringBuilder()
                .append("name=").append(name)
                .append(" type=").append(type())
                .append(" direction=").append(direction.label())
                .append(" toxicity=").append(toxicity);
        attributes().forEach((k, v) -> sb.append(' ').append(k).append('=').append(v));
        return sb.toString();
    }

    protected static Map<String, String> ordered(Object... keysAndValues) {
        Map<String, String> m = new LinkedHashMap<>();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            m.put(String.valueOf(keysAndValues[i]), String.valueOf(keysAndValues[i + 1]));
        }
        return m;
    }
}
