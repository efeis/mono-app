// SESSION SERVICE UNIT TESTS
// no spring context: mocked repository + fixed clock
package com.example.mono_backend.service;

import com.example.mono_backend.model.Session;
import com.example.mono_backend.model.User;
import com.example.mono_backend.repository.SessionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SessionServiceTest {

    static final Instant NOW = Instant.parse("2026-01-01T12:00:00Z");
    static final long TTL_HOURS = 24;

    @Mock SessionRepository sessionRepository;
    SessionService sessionService;
    User doc = new User("doc", "hash");

    @BeforeEach
    void setUp() {
        sessionService = new SessionService(sessionRepository, Clock.fixed(NOW, ZoneOffset.UTC), TTL_HOURS);
    }

    @Test
    void createSession_storesHashOfTokenWithExpiry() {
        String token = sessionService.createSession(doc);

        ArgumentCaptor<Session> saved = ArgumentCaptor.forClass(Session.class);
        verify(sessionRepository).save(saved.capture());
        Session s = saved.getValue();

        assertEquals(SessionService.hash(token), s.getTokenHash());
        assertNotEquals(token, s.getTokenHash()); // raw token is never stored
        assertSame(doc, s.getUser());
        assertEquals(NOW, s.getCreatedAt());
        assertEquals(NOW.plus(Duration.ofHours(TTL_HOURS)), s.getExpiresAt());
    }

    @Test
    void createSession_cleansUpExpiredSessions() {
        sessionService.createSession(doc);
        verify(sessionRepository).deleteByExpiresAtBefore(NOW);
    }

    @Test
    void createSession_tokensAreRandomAndUrlSafe() {
        Set<String> tokens = new HashSet<>();
        for (int i = 0; i < 50; i++) {
            String t = sessionService.createSession(doc);
            assertTrue(t.matches("^[A-Za-z0-9_-]{43}$"), t); // 32 bytes base64url, no padding
            tokens.add(t);
        }
        assertEquals(50, tokens.size());
    }

    @Test
    void findUser_validToken_returnsUser() {
        when(sessionRepository.findByTokenHash(SessionService.hash("tok")))
            .thenReturn(Optional.of(new Session("h", doc, NOW, NOW.plusSeconds(60))));

        assertEquals(Optional.of(doc), sessionService.findUser("tok"));
        verify(sessionRepository, never()).delete(any());
    }

    @Test
    void findUser_unknownToken_isEmpty() {
        when(sessionRepository.findByTokenHash(anyString())).thenReturn(Optional.empty());
        assertTrue(sessionService.findUser("tok").isEmpty());
    }

    @Test
    void findUser_expiredToken_isEmptyAndDeleted() {
        Session expired = new Session("h", doc, NOW.minusSeconds(120), NOW.minusSeconds(1));
        when(sessionRepository.findByTokenHash(anyString())).thenReturn(Optional.of(expired));

        assertTrue(sessionService.findUser("tok").isEmpty());
        verify(sessionRepository).delete(expired);
    }

    @Test
    void findUser_expiringExactlyNow_isExpired() {
        Session s = new Session("h", doc, NOW.minusSeconds(60), NOW);
        when(sessionRepository.findByTokenHash(anyString())).thenReturn(Optional.of(s));

        assertTrue(sessionService.findUser("tok").isEmpty());
    }

    @Test
    void findUser_nullOrBlank_isEmptyWithoutDbLookup() {
        assertTrue(sessionService.findUser(null).isEmpty());
        assertTrue(sessionService.findUser("  ").isEmpty());
        verifyNoInteractions(sessionRepository);
    }

    @Test
    void invalidate_existingSession_deletesIt() {
        Session s = new Session("h", doc, NOW, NOW.plusSeconds(60));
        when(sessionRepository.findByTokenHash(SessionService.hash("tok"))).thenReturn(Optional.of(s));

        assertTrue(sessionService.invalidate("tok"));
        verify(sessionRepository).delete(s);
    }

    @Test
    void invalidate_unknownOrMissingToken_returnsFalse() {
        when(sessionRepository.findByTokenHash(anyString())).thenReturn(Optional.empty());

        assertFalse(sessionService.invalidate("tok"));
        assertFalse(sessionService.invalidate(null));
        verify(sessionRepository, never()).delete(any());
    }

    @Test
    void hash_isStableSha256Hex() {
        // sha-256("abc") from the FIPS 180-2 test vectors
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", SessionService.hash("abc"));
    }
}
