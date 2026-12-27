package com.devpedrogo.aimoviesearcher.exception;

public class TitleNotFoundException extends RuntimeException {
    public TitleNotFoundException(String message, Throwable cause) {
        super(message, cause);
    }
}
