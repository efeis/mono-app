// BEARER AUTH UNIT TESTS
// no spring context: session service is a mockito mock
package com.example.mono_backend.auth;

import com.example.mono_backend.model.User;
import com.example.mono_backend.service.SessionService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class BearerAuthTest {

    @Mock SessionService sessionService;
    @InjectMocks BearerAuth bearerAuth;
    User doc = new User("doc", "hash");

    @Test
    void extractToken_handlesBearerScheme() {
        assertEquals("abc", BearerAuth.extractToken("Bearer abc"));
        assertEquals("abc", BearerAuth.extractToken("bearer  abc "));
        assertNull(BearerAuth.extractToken("Bearer "));
        assertNull(BearerAuth.extractToken("Basic abc"));
        assertNull(BearerAuth.extractToken("abc"));
        assertNull(BearerAuth.extractToken(null));
    }

    @Test
    void require_validToken_returnsUser() {
        when(sessionService.findUser("abc")).thenReturn(Optional.of(doc));
        assertSame(doc, bearerAuth.require("Bearer abc"));
    }

    @Test
    void require_missingHeader_throwsWithoutLookup() {
        assertThrows(UnauthenticatedException.class, () -> bearerAuth.require(null));
        verifyNoInteractions(sessionService);
    }

    @Test
    void require_unknownToken_throws() {
        when(sessionService.findUser("abc")).thenReturn(Optional.empty());
        assertThrows(UnauthenticatedException.class, () -> bearerAuth.require("Bearer abc"));
    }

    @Test
    void optional_noHeader_isAnonymous() {
        assertTrue(bearerAuth.optional(null).isEmpty());
        assertTrue(bearerAuth.optional("").isEmpty());
        verifyNoInteractions(sessionService);
    }

    @Test
    void optional_validToken_returnsUser() {
        when(sessionService.findUser("abc")).thenReturn(Optional.of(doc));
        assertEquals(Optional.of(doc), bearerAuth.optional("Bearer abc"));
    }

    @Test
    void optional_invalidToken_stillThrows() {
        when(sessionService.findUser("abc")).thenReturn(Optional.empty());
        assertThrows(UnauthenticatedException.class, () -> bearerAuth.optional("Bearer abc"));
    }
}
