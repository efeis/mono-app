// USER CONTROLLER
// handles user registration, login, profile management, and follow/unfollow operations
package com.example.mono_backend.controllers;

import com.example.mono_backend.auth.BearerAuth;
import com.example.mono_backend.auth.UnauthenticatedException;
import com.example.mono_backend.dto.CredentialsRequest;
import com.example.mono_backend.model.User;
import com.example.mono_backend.repository.UserRepository;
import com.example.mono_backend.service.AuthService;
import com.example.mono_backend.service.FollowService;
import com.example.mono_backend.service.SessionService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.*;

// controller for handling user-related operations
// allows user registration, login, profile management, and follow/unfollow operations
// register/login return a session token; endpoints that change data need "Authorization: Bearer <token>"

@CrossOrigin(origins = "http://localhost:3000") // allow frontend requests
@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserRepository userRepository;
    private final FollowService followService;
    private final AuthService authService;
    private final SessionService sessionService;
    private final BearerAuth bearerAuth;

    @Autowired
    public UserController(UserRepository userRepository,
                          FollowService followService,
                          AuthService authService,
                          SessionService sessionService,
                          BearerAuth bearerAuth) {
        this.userRepository = userRepository;
        this.followService  = followService;
        this.authService    = authService;
        this.sessionService = sessionService;
        this.bearerAuth     = bearerAuth;
    }

    // USER CREATION & AUTH

    // register a new user account (password is stored as a bcrypt hash) and log in right away
    // response: {"result":"ok","username":..,"token":..} or {"result":"taken"|"invalid"}
    @PostMapping("/register")
    public ResponseEntity<Map<String, String>> registerUser(@RequestBody CredentialsRequest req) {
        return authResponse(authService.register(req.username(), req.password()));
    }

    // authenticate user login
    // response: {"result":"ok","username":..,"token":..} or {"result":"wrong-password"|"not-found"|"invalid"}
    @PostMapping("/login")
    public ResponseEntity<Map<String, String>> loginUser(@RequestBody CredentialsRequest req) {
        return authResponse(authService.login(req.username(), req.password()));
    }

    // log out: the token stops working immediately
    @PostMapping("/logout")
    public String logout(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth) {
        if (!sessionService.invalidate(BearerAuth.extractToken(auth))) {
            throw new UnauthenticatedException("invalid or expired token");
        }
        return "logged-out";
    }

    // on success: issue a session token. failures keep the old 200 + result code (400 for invalid input)
    private ResponseEntity<Map<String, String>> authResponse(AuthService.Result result) {
        String code = result.status().code();
        if (result.status() == AuthService.Status.OK) {
            User user = result.user();
            String token = sessionService.createSession(user);
            return ResponseEntity.ok(Map.of("result", code, "username", user.getUsername(), "token", token));
        }
        if (result.status() == AuthService.Status.INVALID) {
            return ResponseEntity.badRequest().body(Map.of("result", code));
        }
        return ResponseEntity.ok(Map.of("result", code));
    }

    // PROFILE MANAGEMENT

    // get user profile information
    // fullName and bio are public; the e-mail is only included when the token belongs to that user
    @GetMapping("/profile")
    public Map<String, String> getProfile(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
            @RequestParam String username) {
        User viewer = bearerAuth.optional(auth).orElse(null);
        return userRepository.findByUsername(username)
            .map(user -> {
                Map<String, String> profile = new LinkedHashMap<>();
                profile.put("fullName", Optional.ofNullable(user.getFullName()).orElse(""));
                profile.put("bio",      Optional.ofNullable(user.getBio()).orElse(""));
                if (viewer != null && viewer.getId().equals(user.getId())) {
                    profile.put("email", Optional.ofNullable(user.getEmail()).orElse(""));
                }
                return profile;
            })
            .orElse(Map.of()); // return empty map if user not found
    }

    // update the logged-in user's profile information
    @PutMapping("/profile")
    public ResponseEntity<String> updateProfile(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
            @RequestBody Map<String, String> req) {
        User user = bearerAuth.require(auth);
        if (isSomeoneElse(req.get("username"), user)) return forbidden();

        // e-mail is unique: store it trimmed, store "" as null (no e-mail), 409 if someone else has it
        if (req.containsKey("email")) {
            String email = req.get("email") == null ? "" : req.get("email").trim();
            if (email.isEmpty()) {
                email = null;
            } else if (userRepository.existsByEmailIgnoreCaseAndIdNot(email, user.getId())) {
                return emailTaken();
            }
            user.setEmail(email);
        }

        // update only provided fields
        user.setFullName(req.getOrDefault("fullName", user.getFullName()));
        user.setBio(req.getOrDefault("bio", user.getBio()));
        try {
            userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            return emailTaken(); // same e-mail saved by someone else in the meantime
        }
        return ResponseEntity.ok("updated");
    }

    // UTILITY ENDPOINTS

    // check if username exists
    @GetMapping("/exists")
    public Map<String, Boolean> userExists(@RequestParam String username) {
        boolean exists = userRepository.existsByUsernameIgnoreCase(username);
        return Map.of("exists", exists);
    }

    // search for users by username pattern
    @GetMapping("/search")
    public List<Map<String,Object>> searchUsers(
            @RequestParam("q") String q,      // search query
            @RequestParam("me") String me     // current user (to check follow status)
    ) {
        var matches = userRepository
            .findByUsernameContainingIgnoreCase(q);

        return matches.stream()
            .map(u -> Map.<String,Object>of(
                "username",    u.getUsername(),
                "isFollowing", followService.getFollowing(me)
                                            .contains(u.getUsername())
            ))
            .toList();
    }

    // FOLLOW / UNFOLLOW 

    // follow another user as the logged-in user
    @PostMapping("/follow")
    public ResponseEntity<String> follow(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
            @RequestBody Map<String,String> req) {
        User me = bearerAuth.require(auth);
        if (isSomeoneElse(req.get("follower"), me)) return forbidden();

        String following = req.get("following");
        // validate input
        if (following == null || following.equals(me.getUsername())) {
            return ResponseEntity.ok("invalid");
        }
        if (userRepository.findByUsername(following).isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body("user-not-found");
        }
        followService.follow(me.getUsername(), following);
        return ResponseEntity.ok("ok");
    }

    // unfollow a user as the logged-in user
    @DeleteMapping("/follow")
    public ResponseEntity<String> unfollow(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
            @RequestBody Map<String,String> req) {
        User me = bearerAuth.require(auth);
        if (isSomeoneElse(req.get("follower"), me)) return forbidden();

        String following = req.get("following");
        // validate input
        if (following == null || following.equals(me.getUsername())) {
            return ResponseEntity.ok("invalid");
        }
        followService.unfollow(me.getUsername(), following);
        return ResponseEntity.ok("ok");
    }

    // get list of users following this user
    @GetMapping("/followers")
    public Map<String,Set<String>> getFollowers(@RequestParam String username) {
        Set<String> followers = followService.getFollowers(username);
        return Map.of("followers", followers);
    }

    // get list of users this user is following
    @GetMapping("/following")
    public Map<String,Set<String>> getFollowing(@RequestParam String username) {
        Set<String> following = followService.getFollowing(username);
        return Map.of("following", following);
    }

    // HELPERS

    // the body names a different user than the token -> trying to act for someone else
    private static boolean isSomeoneElse(String claimedUsername, User me) {
        return claimedUsername != null && !claimedUsername.equals(me.getUsername());
    }

    private static ResponseEntity<String> emailTaken() {
        return ResponseEntity.status(HttpStatus.CONFLICT).body("email-taken");
    }

    private static ResponseEntity<String> forbidden() {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body("unauthorized");
    }
}
