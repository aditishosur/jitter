package com.jitter.cli;

import com.jitter.core.Endpoint;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

public final class CtlCommand {
    private CtlCommand() {}

    public static int run(String[] argv) {
        Endpoint control = new Endpoint("127.0.0.1", 9474);
        int first = 0;
        if (argv.length >= 2 && argv[0].equals("--control")) {
            control = Endpoint.parse(argv[1], "127.0.0.1");
            first = 2;
        }
        String[] words = Arrays.copyOfRange(argv, first, argv.length);

        try (Socket s = new Socket()) {                        // socket()
            s.connect(control.toSocketAddress(), 3_000);       // connect(): TCP 3-way handshake
            s.setSoTimeout(30_000);
            BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
            Writer out = new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8);
            if (words.length > 0) return send(String.join(" ", words), in, out) ? 0 : 1;
            return interactive(control, in, out);
        } catch (IOException e) {
            System.err.println("error: cannot reach control server at " + control + " (" + e.getMessage()
                    + "). Is 'jitter start' running?");
            return 1;
        }
    }

    /** Sends one command, prints the reply, returns true for OK. */
    private static boolean send(String line, BufferedReader in, Writer out) throws IOException {
        out.write(line + "\r\n");
        out.flush();
        String status = in.readLine();
        if (status == null) throw new IOException("server closed the connection");
        System.out.println(status);
        String l;
        while ((l = in.readLine()) != null && !l.equals("END")) System.out.println(l);
        return status.startsWith("OK");
    }

    private static int interactive(Endpoint control, BufferedReader in, Writer out) throws IOException {
        System.out.println("connected to " + control + ". Type HELP, or QUIT to leave.");
        BufferedReader console = new BufferedReader(new InputStreamReader(System.in));
        while (true) {
            System.out.print("jitter> ");
            System.out.flush();
            String line = console.readLine();
            if (line == null) { send("QUIT", in, out); return 0; }   // Ctrl-D / Ctrl-Z
            if (line.isBlank()) continue;
            send(line.trim(), in, out);
            if (line.trim().equalsIgnoreCase("QUIT")) return 0;
        }
    }
}
