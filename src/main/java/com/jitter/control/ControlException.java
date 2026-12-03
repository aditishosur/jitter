package com.jitter.control;

/** A protocol error with its code, e.g. NOT_FOUND; becomes "ERR <code> <message>". */
public final class ControlException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    private final String code;

    public ControlException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String code() { return code; }
}
