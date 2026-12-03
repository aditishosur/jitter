package com.jitter.cli;

/** Bad command-line usage: Main prints it and exits with code 2. */
public final class UsageException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public UsageException(String message) { super(message); }
}
