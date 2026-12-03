package com.jitter;

import com.jitter.cli.CtlCommand;
import com.jitter.cli.StartCommand;
import com.jitter.cli.UsageException;

import java.util.Arrays;

public final class Main {
    static final String VERSION = "1.0.0";

    private static final String USAGE = """
            jitter - TCP network chaos proxy

            usage:
              jitter start [--proxy NAME,LISTEN,UPSTREAM]... [--control HOST:PORT]
                           [--max-connections N] [--buffer-size BYTES] [--connect-timeout MS] [--verbose]
              jitter ctl [--control HOST:PORT] [COMMAND ...]
              jitter help | version

            example:
              jitter start --proxy web,9000,localhost:8000
              jitter ctl toxic add web slow latency downstream latency=1000 jitter=100
            """;

    public static void main(String[] args) {
        int code;
        try {
            code = dispatch(args);
        } catch (UsageException | IllegalArgumentException e) {
            System.err.println("error: " + e.getMessage());
            System.err.println("run 'jitter help' for usage");
            code = 2;
        }
        // Exit explicitly only on failure: System.exit inside a running shutdown would block forever.
        if (code != 0) System.exit(code);
    }

    static int dispatch(String[] args) {
        if (args.length == 0) {
            System.err.print(USAGE);
            return 2;
        }
        String[] rest = Arrays.copyOfRange(args, 1, args.length);
        return switch (args[0]) {
            case "start" -> StartCommand.run(rest);
            case "ctl" -> CtlCommand.run(rest);
            case "version", "--version" -> { System.out.println("jitter " + VERSION); yield 0; }
            case "help", "--help", "-h" -> { System.out.print(USAGE); yield 0; }
            default -> throw new UsageException("unknown command '" + args[0] + "'");
        };
    }
}
