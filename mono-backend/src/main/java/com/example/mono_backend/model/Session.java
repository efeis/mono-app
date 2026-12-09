package com.example.mono_backend.model;

import jakarta.persistence.*;
import java.time.Instant;

// SESSION ENTITY
// one logged-in session = one opaque random token handed to the client.
// only the sha-256 hash of the token is stored, so a db leak does not leak usable tokens.

@Entity
@Table(name = "sessions")
public class Session {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "token_hash", nullable = false, unique = true, length = 64) // hex sha-256
    private String tokenHash;

    @ManyToOne(optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(nullable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant expiresAt;

    // CONSTRUCTORS:
    public Session() {} // required by JPA

    public Session(String tokenHash, User user, Instant createdAt, Instant expiresAt) {
        this.tokenHash = tokenHash;
        this.user      = user;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
    }

    // getters
    public Long getId() { return id; }

    public String getTokenHash() { return tokenHash; }

    public User getUser() { return user; }

    public Instant getCreatedAt() { return createdAt; }

    public Instant getExpiresAt() { return expiresAt; }
}
