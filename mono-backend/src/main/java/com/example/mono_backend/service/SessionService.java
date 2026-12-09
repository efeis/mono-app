package com.example.mono_backend.service;

// SESSION SERVICE
// issues, checks and revokes opaque session tokens.
// a token is 32 random bytes from SecureRandom (base64url encoded). the client sends it as
// "Authorization: Bearer <token>"; we hash it and look the hash up in the sessions table.

import com.example.mono_backend.model.Session;
import com.example.mono_backend.model.User;
import com.example.mono_backend.repository.SessionRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;

@Service
public class SessionService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int TOKEN_BYTES = 32; // 256 bits

    private final SessionRepository sessionRepository;
    private final Clock clock;
    private final Duration ttl;

    public SessionService(SessionRepository sessionRepository,
                          Clock clock,
                          @Value("${app.session.ttl-hours:168}") long ttlHours) { // default 7 days
        this.sessionRepository = sessionRepository;
        this.clock = clock;
        this.ttl   = Duration.ofHours(ttlHours);
    }

    // start a new session for the user and return the raw token (only time it exists in plain form)
    @Transactional
    public String createSession(User user) {
        Instant now = clock.instant();
        sessionRepository.deleteByExpiresAtBefore(now); // cheap cleanup, no scheduler needed

        byte[] bytes = new byte[TOKEN_BYTES];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

        sessionRepository.save(new Session(hash(token), user, now, now.plus(ttl)));
        return token;
    }

    // find the user behind a token; empty if the token is unknown or expired
    @Transactional
    public Optional<User> findUser(String token) {
        if (token == null || token.isBlank()) return Optional.empty();

        var optSession = sessionRepository.findByTokenHash(hash(token));
        if (optSession.isEmpty()) return Optional.empty();

        Session session = optSession.get();
        if (!session.getExpiresAt().isAfter(clock.instant())) {
            sessionRepository.delete(session); // expired: forget it
            return Optional.empty();
        }
        return Optional.of(session.getUser());
    }

    // log out: delete the session. returns false if the token was not a valid session
    @Transactional
    public boolean invalidate(String token) {
        if (token == null || token.isBlank()) return false;
        var optSession = sessionRepository.findByTokenHash(hash(token));
        optSession.ifPresent(sessionRepository::delete);
        return optSession.isPresent();
    }

    // sha-256 as lowercase hex
    public static String hash(String token) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e); // every JVM ships it
        }
    }
}
