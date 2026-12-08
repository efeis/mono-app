package com.example.mono_backend.auth;

// BEARER AUTH
// small helper the controllers call to turn the Authorization header into the acting user.
// the acting user always comes from the token, never from request params or the body.

import com.example.mono_backend.model.User;
import com.example.mono_backend.service.SessionService;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
public class BearerAuth {

    private static final String PREFIX = "Bearer ";

    private final SessionService sessionService;

    public BearerAuth(SessionService sessionService) {
        this.sessionService = sessionService;
    }

    // for endpoints that change data: no valid token -> 401
    public User require(String authorizationHeader) {
        String token = extractToken(authorizationHeader);
        if (token == null) throw new UnauthenticatedException("missing token");
        return sessionService.findUser(token)
                .orElseThrow(() -> new UnauthenticatedException("invalid or expired token"));
    }

    // for public read endpoints: no header -> anonymous (empty).
    // a header that is present but invalid still gives 401, so the client notices an expired session.
    public Optional<User> optional(String authorizationHeader) {
        if (authorizationHeader == null || authorizationHeader.isBlank()) return Optional.empty();
        return Optional.of(require(authorizationHeader));
    }

    // "Bearer abc" -> "abc"; anything else -> null
    public static String extractToken(String authorizationHeader) {
        if (authorizationHeader == null) return null;
        if (!authorizationHeader.regionMatches(true, 0, PREFIX, 0, PREFIX.length())) return null;
        String token = authorizationHeader.substring(PREFIX.length()).trim();
        return token.isEmpty() ? null : token;
    }
}
