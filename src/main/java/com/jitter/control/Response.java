package com.jitter.control;

import java.util.List;

public record Response(String status, List<String> lines, boolean closeAfter) {
    public static Response ok(String message) { return new Response("OK " + message, List.of(), false); }
    public static Response data(List<String> lines) { return new Response("OK", List.copyOf(lines), false); }
    public static Response bye() { return new Response("OK bye", List.of(), true); }

    public static Response error(String code, String message) {
        String oneLine = message == null ? "" : message.replaceAll("[\\r\\n]+", " ");
        return new Response("ERR " + code + " " + oneLine, List.of(), false);
    }

    public boolean isOk() { return status.startsWith("OK"); }

    public String render() {
        StringBuilder sb = new StringBuilder(status).append("\r\n");
        for (String line : lines) sb.append(line).append("\r\n");
        return sb.append("END\r\n").toString();
    }
}
