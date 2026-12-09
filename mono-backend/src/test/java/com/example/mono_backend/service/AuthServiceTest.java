// AUTH SERVICE UNIT TESTS
// no spring context: mocked user repository + a real (fast, strength 4) bcrypt encoder
package com.example.mono_backend.service;

import com.example.mono_backend.model.User;
import com.example.mono_backend.repository.UserRepository;
import com.example.mono_backend.service.AuthService.Status;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock UserRepository userRepository;
    PasswordEncoder encoder = new BCryptPasswordEncoder(4);
    AuthService authService;

    @BeforeEach
    void setUp() {
        authService = new AuthService(userRepository, encoder);
    }

    // REGISTER

    @Test
    void register_newUser_savesBcryptHash() {
        when(userRepository.existsByUsernameIgnoreCase("frodo")).thenReturn(false);
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        var result = authService.register("frodo", "ringbearer");

        assertEquals(Status.OK, result.status());
        assertEquals("frodo", result.user().getUsername());
        assertTrue(AuthService.isBcryptHash(result.user().getPassword()));
        assertTrue(encoder.matches("ringbearer", result.user().getPassword()));
    }

    @Test
    void register_takenUsername_returnsTaken() {
        when(userRepository.existsByUsernameIgnoreCase("samwise")).thenReturn(true);

        var result = authService.register("samwise", "gardener");

        assertEquals(Status.TAKEN, result.status());
        assertNull(result.user());
        verify(userRepository, never()).save(any());
    }

    @Test
    void register_raceOnSave_returnsTakenInsteadOfError() {
        // the existence check passes, but another request saved the same username first
        when(userRepository.existsByUsernameIgnoreCase("frodo")).thenReturn(false);
        when(userRepository.save(any(User.class)))
            .thenThrow(new DataIntegrityViolationException("unique constraint on users.username"));

        var result = authService.register("frodo", "ringbearer");

        assertEquals(Status.TAKEN, result.status());
        assertNull(result.user());
    }

    @Test
    void register_blankInput_returnsInvalid() {
        assertEquals(Status.INVALID, authService.register("", "pw").status());
        assertEquals(Status.INVALID, authService.register("frodo", " ").status());
        assertEquals(Status.INVALID, authService.register(null, null).status());
        verifyNoInteractions(userRepository);
    }

    // LOGIN

    @Test
    void login_unknownUser_returnsNotFound() {
        when(userRepository.findByUsername("sauron")).thenReturn(Optional.empty());
        assertEquals(Status.NOT_FOUND, authService.login("sauron", "darkness").status());
    }

    @Test
    void login_bcryptUser_correctPassword_ok() {
        User u = new User("aragorn", encoder.encode("anduril"));
        when(userRepository.findByUsername("aragorn")).thenReturn(Optional.of(u));

        var result = authService.login("aragorn", "anduril");

        assertEquals(Status.OK, result.status());
        assertSame(u, result.user());
        verify(userRepository, never()).save(any()); // already hashed, nothing to upgrade
    }

    @Test
    void login_bcryptUser_wrongPassword_rejected() {
        when(userRepository.findByUsername("gimli"))
            .thenReturn(Optional.of(new User("gimli", encoder.encode("axe"))));

        assertEquals(Status.WRONG_PASSWORD, authService.login("gimli", "wrong").status());
    }

    @Test
    void login_bcryptUser_typingTheHashItself_isRejected() {
        String hash = encoder.encode("axe");
        when(userRepository.findByUsername("gimli")).thenReturn(Optional.of(new User("gimli", hash)));

        assertEquals(Status.WRONG_PASSWORD, authService.login("gimli", hash).status());
    }

    @Test
    void login_legacyPlainText_correctPassword_isUpgraded() {
        User u = new User("sam", "potatoes");
        when(userRepository.findByUsername("sam")).thenReturn(Optional.of(u));

        var result = authService.login("sam", "potatoes");

        assertEquals(Status.OK, result.status());
        verify(userRepository).save(u);
        assertTrue(AuthService.isBcryptHash(u.getPassword()));
        assertTrue(encoder.matches("potatoes", u.getPassword()));
    }

    @Test
    void login_legacyPlainText_wrongPassword_isRejectedAndNotUpgraded() {
        User u = new User("sam", "potatoes");
        when(userRepository.findByUsername("sam")).thenReturn(Optional.of(u));

        assertEquals(Status.WRONG_PASSWORD, authService.login("sam", "taters").status());
        verify(userRepository, never()).save(any());
        assertEquals("potatoes", u.getPassword());
    }

    @Test
    void login_missingInput_returnsInvalid() {
        assertEquals(Status.INVALID, authService.login(null, "pw").status());
        assertEquals(Status.INVALID, authService.login("sam", null).status());
        verifyNoInteractions(userRepository);
    }

    // HELPERS

    @Test
    void isBcryptHash_recognisesOnlyBcrypt() {
        assertTrue(AuthService.isBcryptHash(encoder.encode("x")));
        assertTrue(AuthService.isBcryptHash("$2b$12$" + "a".repeat(53)));
        assertFalse(AuthService.isBcryptHash("potatoes"));
        assertFalse(AuthService.isBcryptHash("$2a$10$tooShort"));
        assertFalse(AuthService.isBcryptHash(null));
    }

    @Test
    void statusCodes_matchApiStrings() {
        assertEquals("ok", Status.OK.code());
        assertEquals("taken", Status.TAKEN.code());
        assertEquals("invalid", Status.INVALID.code());
        assertEquals("wrong-password", Status.WRONG_PASSWORD.code());
        assertEquals("not-found", Status.NOT_FOUND.code());
    }
}
