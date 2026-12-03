package com.jitter.util;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

public final class Log {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");
    private static volatile boolean verbose = false;

    private Log() {}

    public static void setVerbose(boolean on) { verbose = on; }
    public static void debug(String fmt, Object... args) { if (verbose) print("DEBUG", fmt, args); }
    public static void info(String fmt, Object... args)  { print("INFO", fmt, args); }
    public static void warn(String fmt, Object... args)  { print("WARN", fmt, args); }

    public static void error(String fmt, Throwable t, Object... args) {
        print("ERROR", fmt, args);
        if (t != null) t.printStackTrace(System.err);
    }

    private static void print(String level, String fmt, Object... args) {
        System.err.printf("%s %-5s [%s] %s%n", LocalTime.now().format(TIME), level,
                Thread.currentThread().getName(), String.format(fmt, args));
    }
}
