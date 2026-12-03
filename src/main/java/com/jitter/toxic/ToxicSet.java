package com.jitter.toxic;

import com.jitter.core.Direction;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Writers read lock-free snapshots; the rare control-plane writes are synchronized. */
public final class ToxicSet {
    private final Map<String, Toxic> byName = new LinkedHashMap<>();
    private volatile List<Toxic> upstream = List.of();
    private volatile List<Toxic> downstream = List.of();

    /** @return false if a toxic with this name already exists */
    public synchronized boolean add(Toxic toxic) {
        if (byName.containsKey(toxic.name())) return false;
        byName.put(toxic.name(), toxic);
        publish();
        return true;
    }

    /** @return false if no toxic has this name */
    public synchronized boolean remove(String name) {
        if (byName.remove(name) == null) return false;
        publish();
        return true;
    }

    public synchronized void clear() {
        byName.clear();
        publish();
    }

    public synchronized List<Toxic> all() { return List.copyOf(byName.values()); }

    public int size() { return upstream.size() + downstream.size(); }

    public List<Toxic> forDirection(Direction d) { return d == Direction.UPSTREAM ? upstream : downstream; }

    /** By identity, because Toxic does not override equals. */
    public boolean contains(Toxic toxic) { return forDirection(toxic.direction()).contains(toxic); }

    private void publish() {
        upstream = byName.values().stream().filter(t -> t.direction() == Direction.UPSTREAM).toList();
        downstream = byName.values().stream().filter(t -> t.direction() == Direction.DOWNSTREAM).toList();
    }
}
