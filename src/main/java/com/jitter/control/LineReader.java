package com.jitter.control;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** Reads \n-terminated lines with a hard size limit (BufferedReader.readLine has none). */
public final class LineReader {
    public static final class LineTooLongException extends IOException {
        private static final long serialVersionUID = 1L;

        LineTooLongException(int max) { super("request line exceeds " + max + " bytes"); }
    }

    private final InputStream in;
    private final int maxBytes;

    public LineReader(InputStream in, int maxBytes) {
        this.in = new BufferedInputStream(in);
        this.maxBytes = maxBytes;
    }

    /** @return the line without \r\n, or null at end of stream */
    public String readLine() throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        int b;
        while ((b = in.read()) != -1) {
            if (b == '\n') return toLine(buf);
            if (buf.size() >= maxBytes) throw new LineTooLongException(maxBytes);
            buf.write(b);
        }
        return buf.size() == 0 ? null : toLine(buf);
    }

    private static String toLine(ByteArrayOutputStream buf) {
        String s = buf.toString(StandardCharsets.UTF_8);
        return s.endsWith("\r") ? s.substring(0, s.length() - 1) : s;
    }
}
