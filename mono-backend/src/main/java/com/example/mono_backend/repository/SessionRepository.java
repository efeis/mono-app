package com.example.mono_backend.repository;

import com.example.mono_backend.model.Session;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Optional;

// SESSION REPOSITORY
// database access layer for login sessions
public interface SessionRepository extends JpaRepository<Session, Long> {
    // look up a session by the hash of its token
    Optional<Session> findByTokenHash(String tokenHash);

    // housekeeping: remove sessions that are already expired
    void deleteByExpiresAtBefore(Instant cutoff);
}
