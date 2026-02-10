package com.labelable.exception;

public class FastAPIException extends RuntimeException {
    public FastAPIException(String message) {
        super(message);
    }

    public FastAPIException(String message, Throwable cause) {
        super(message, cause);
    }
}