package com.example.mono_backend.auth;

// thrown when a request needs a logged-in user but the token is missing, unknown or expired.
// AuthExceptionHandler turns it into a 401.
public class UnauthenticatedException extends RuntimeException {
    public UnauthenticatedException(String message) {
        super(message);
    }
}
