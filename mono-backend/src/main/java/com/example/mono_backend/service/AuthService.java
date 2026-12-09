package com.example.mono_backend.service;

// AUTH SERVICE
// registration and login with bcrypt password hashes.
// users created before hashing was added still have plain-text passwords in the db:
// they can log in once with the plain-text match, and the password is re-hashed right away.

import com.example.mono_backend.model.User;
import com.example.mono_backend.repository.UserRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.regex.Pattern;

@Service
public class AuthService {

    // what a bcrypt hash looks like: $2a$10$ + 53 chars of salt and hash
    private static final Pattern BCRYPT_HASH =
        Pattern.compile("^\\$2[aby]?\\$\\d{2}\\$[./A-Za-z0-9]{53}$");

    public enum Status {
        OK("ok"), TAKEN("taken"), INVALID("invalid"),
        WRONG_PASSWORD("wrong-password"), NOT_FOUND("not-found");

        private final String code;
        Status(String code) { this.code = code; }
        public String code() { return code; } // string the api sends back
    }

    // outcome of register/login; user is only set when status is OK
    public record Result(Status status, User user) {
        static Result of(Status status) { return new Result(status, null); }
    }

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository  = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    // create a new account with a hashed password
    public Result register(String username, String password) {
        if (isBlank(username) || isBlank(password)) return Result.of(Status.INVALID);
        if (userRepository.existsByUsernameIgnoreCase(username)) return Result.of(Status.TAKEN);

        try {
            User user = userRepository.save(new User(username, passwordEncoder.encode(password)));
            return new Result(Status.OK, user);
        } catch (DataIntegrityViolationException e) {
            // someone registered the same username between the check above and this save
            return Result.of(Status.TAKEN);
        }
    }

    // check username + password
    public Result login(String username, String password) {
        if (isBlank(username) || password == null) return Result.of(Status.INVALID);

        var optUser = userRepository.findByUsername(username);
        if (optUser.isEmpty()) return Result.of(Status.NOT_FOUND);
        User user = optUser.get();
        String stored = user.getPassword();

        if (isBcryptHash(stored)) {
            return passwordEncoder.matches(password, stored)
                ? new Result(Status.OK, user)
                : Result.of(Status.WRONG_PASSWORD);
        }

        // legacy plain-text password: accept the exact match once and upgrade it to bcrypt
        if (constantTimeEquals(stored, password)) {
            user.setPassword(passwordEncoder.encode(password));
            userRepository.save(user);
            return new Result(Status.OK, user);
        }
        return Result.of(Status.WRONG_PASSWORD);
    }

    static boolean isBcryptHash(String value) {
        return value != null && BCRYPT_HASH.matcher(value).matches();
    }

    private static boolean constantTimeEquals(String a, String b) {
        if (a == null || b == null) return false;
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
