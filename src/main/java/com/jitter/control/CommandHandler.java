package com.jitter.control;

import com.jitter.core.Direction;
import com.jitter.core.Endpoint;
import com.jitter.core.ProxyManager;
import com.jitter.core.ProxyServer;
import com.jitter.core.ProxyStats;
import com.jitter.toxic.Toxic;
import com.jitter.toxic.ToxicFactory;
import com.jitter.util.Log;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class CommandHandler {
    static final List<String> HELP = List.of(
            "PING",
            "PROXY LIST",
            "PROXY ADD <name> <listen> <upstream>",
            "PROXY REMOVE <name>",
            "TOXIC ADD <proxy> <name> <type> <direction> [toxicity=F] [key=value ...]",
            "TOXIC REMOVE <proxy> <name>",
            "TOXIC LIST <proxy>",
            "STATS [<proxy>]",
            "RESET",
            "QUIT");

    private final ProxyManager manager;

    public CommandHandler(ProxyManager manager) { this.manager = manager; }

    public Response handle(String line) {
        String[] w = line.trim().split("\\s+");
        try {
            return switch (w[0].toUpperCase(Locale.ROOT)) {
                case "PING" -> { expect(w, 1, "PING"); yield Response.ok("PONG"); }
                case "HELP" -> Response.data(HELP);
                case "PROXY" -> proxy(w);
                case "TOXIC" -> toxic(w);
                case "STATS" -> stats(w);
                case "RESET" -> { expect(w, 1, "RESET"); manager.clearAllToxics(); yield Response.ok("all toxics removed"); }
                case "QUIT" -> Response.bye();
                default -> throw new ControlException("UNKNOWN_COMMAND", "unknown command '" + w[0] + "', try HELP");
            };
        } catch (ControlException e) {
            return Response.error(e.code(), e.getMessage());
        } catch (IllegalArgumentException e) {
            return Response.error("BAD_ARGS", e.getMessage());
        } catch (RuntimeException e) {
            Log.error("control command failed: %s", e, line);
            return Response.error("INTERNAL", e.toString());
        }
    }

    private Response proxy(String[] w) {
        return switch (sub(w, "PROXY")) {
            case "LIST" -> {
                expect(w, 2, "PROXY LIST");
                yield Response.data(manager.list().stream().map(p -> "name=%s listen=%s upstream=%s active=%d toxics=%d"
                        .formatted(p.name(), p.listenAddress(), p.upstream(), p.stats().active(), p.toxics().size()))
                        .toList());
            }
            case "ADD" -> {
                expect(w, 5, "PROXY ADD <name> <listen> <upstream>");
                Endpoint listen = Endpoint.parse(w[3], "127.0.0.1");
                Endpoint upstream = Endpoint.parse(w[4], null);
                try {
                    ProxyServer p = manager.add(w[2], listen, upstream);
                    yield Response.ok("proxy " + p.name() + " listening on " + p.listenAddress());
                } catch (IllegalStateException e) {
                    throw new ControlException("ALREADY_EXISTS", e.getMessage());
                } catch (IOException e) {
                    throw new ControlException("BIND_FAILED", "cannot listen on " + listen + ": " + e.getMessage());
                }
            }
            case "REMOVE" -> {
                expect(w, 3, "PROXY REMOVE <name>");
                if (!manager.remove(w[2])) throw noProxy(w[2]);
                yield Response.ok("proxy " + w[2] + " removed");
            }
            default -> throw new IllegalArgumentException("expected PROXY LIST, ADD or REMOVE");
        };
    }

    private Response toxic(String[] w) {
        return switch (sub(w, "TOXIC")) {
            case "ADD" -> {
                if (w.length < 6) throw new IllegalArgumentException(
                        "usage: TOXIC ADD <proxy> <name> <type> <direction> [toxicity=F] [key=value ...]");
                ProxyServer p = requireProxy(w[2]);
                Map<String, String> attrs = new LinkedHashMap<>();
                for (int i = 6; i < w.length; i++) {
                    int eq = w[i].indexOf('=');
                    if (eq <= 0 || eq == w[i].length() - 1) {
                        throw new IllegalArgumentException("expected key=value, got '" + w[i] + "'");
                    }
                    if (attrs.put(w[i].substring(0, eq), w[i].substring(eq + 1)) != null) {
                        throw new IllegalArgumentException("duplicate attribute '" + w[i].substring(0, eq) + "'");
                    }
                }
                double toxicity = parseToxicity(attrs.remove("toxicity"));
                Toxic t = ToxicFactory.create(w[3], w[4], Direction.parse(w[5]), toxicity, attrs);
                if (!p.toxics().add(t)) {
                    throw new ControlException("ALREADY_EXISTS", "toxic '" + w[3] + "' already exists on '" + p.name() + "'");
                }
                yield Response.ok("toxic " + t.name() + " added to " + p.name());
            }
            case "REMOVE" -> {
                expect(w, 4, "TOXIC REMOVE <proxy> <name>");
                ProxyServer p = requireProxy(w[2]);
                if (!p.toxics().remove(w[3])) {
                    throw new ControlException("NOT_FOUND", "no toxic named '" + w[3] + "' on '" + p.name() + "'");
                }
                yield Response.ok("toxic " + w[3] + " removed from " + p.name());
            }
            case "LIST" -> {
                expect(w, 3, "TOXIC LIST <proxy>");
                yield Response.data(requireProxy(w[2]).toxics().all().stream().map(Toxic::describe).toList());
            }
            default -> throw new IllegalArgumentException("expected TOXIC ADD, REMOVE or LIST");
        };
    }

    private Response stats(String[] w) {
        if (w.length > 2) throw new IllegalArgumentException("usage: STATS [<proxy>]");
        List<ProxyServer> targets = w.length == 2 ? List.of(requireProxy(w[1])) : manager.list();
        return Response.data(targets.stream().map(p -> {
            ProxyStats s = p.stats();
            return ("proxy=%s listen=%s upstream=%s active=%d total=%d rejected=%d upstream_failures=%d "
                    + "bytes_up=%d bytes_down=%d toxics=%d").formatted(p.name(), p.listenAddress(), p.upstream(),
                    s.active(), s.total(), s.rejected(), s.upstreamFailures(), s.bytesUp(), s.bytesDown(), p.toxics().size());
        }).toList());
    }

    private static double parseToxicity(String text) {
        if (text == null) return 1.0;
        try {
            return Double.parseDouble(text);   // range is checked by Toxic's constructor
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("toxicity: expected 0.0..1.0, got '" + text + "'");
        }
    }

    private static String sub(String[] w, String cmd) {
        if (w.length < 2) throw new IllegalArgumentException(cmd + " needs a subcommand, try HELP");
        return w[1].toUpperCase(Locale.ROOT);
    }

    private static void expect(String[] w, int count, String usage) {
        if (w.length != count) throw new IllegalArgumentException("usage: " + usage);
    }

    private ProxyServer requireProxy(String name) { return manager.get(name).orElseThrow(() -> noProxy(name)); }

    private static ControlException noProxy(String name) {
        return new ControlException("NOT_FOUND", "no proxy named '" + name + "'");
    }
}
