package com.auction.common.exception;

// BẮT BUỘC phải có 'extends Exception'
public class AuthenticationException extends Exception {

    public AuthenticationException(String message) {
        super(message);
    }

    public AuthenticationException(String message, Throwable cause) {
        super(message, cause);
    }
}