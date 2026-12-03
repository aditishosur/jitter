package com.jitter.cli;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

final class Args {
    private final Deque<String> rest;

    Args(String[] argv) { rest = new ArrayDeque<>(List.of(argv)); }

    boolean hasNext() { return !rest.isEmpty(); }
    String next() { return rest.pop(); }

    String value(String flag) {
        if (rest.isEmpty() || rest.peek().startsWith("--")) throw new UsageException(flag + " needs a value");
        return rest.pop();
    }

    int intValue(String flag) {
        String v = value(flag);
        try {
            return Integer.parseInt(v);
        } catch (NumberFormatException e) {
            throw new UsageException(flag + " expects a number, got '" + v + "'");
        }
    }
}
