// AUTH INTEGRATION TESTS
// full spring context + h2: tokens, 401/403 rules, bcrypt storage, legacy password upgrade, logout
package com.example.mono_backend;

import com.example.mono_backend.model.Post;
import com.example.mono_backend.model.Session;
import com.example.mono_backend.model.User;
import com.example.mono_backend.repository.FollowRepository;
import com.example.mono_backend.repository.LikeRepository;
import com.example.mono_backend.repository.PostRepository;
import com.example.mono_backend.repository.SessionRepository;
import com.example.mono_backend.repository.UserRepository;
import com.example.mono_backend.service.SessionService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase.Replace;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
@AutoConfigureTestDatabase(replace = Replace.ANY)
class AuthIntegrationTest {

    @Autowired MockMvc           mockMvc;
    @Autowired ObjectMapper      mapper;
    @Autowired UserRepository    userRepo;
    @Autowired PostRepository    postRepo;
    @Autowired LikeRepository    likeRepo;
    @Autowired FollowRepository  followRepo;
    @Autowired SessionRepository sessionRepo;
    @Autowired SessionService    sessionService;
    @Autowired PasswordEncoder   passwordEncoder;

    @BeforeEach
    void purge() {
        sessionRepo.deleteAll();
        likeRepo.deleteAll();
        followRepo.deleteAll();
        postRepo.deleteAll();
        userRepo.deleteAll();
    }

    // HELPERS

    // log in through the real endpoint and return "Bearer <token>"
    private String loginBearer(String username, String password) throws Exception {
        String json = mockMvc.perform(post("/api/users/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(credentials(username, password)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("ok"))
                .andReturn().getResponse().getContentAsString();
        return "Bearer " + mapper.readTree(json).get("token").asText();
    }

    private static String credentials(String username, String password) {
        return "{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}";
    }

    // every endpoint that changes data, with a valid body
    private List<RequestBuilder> mutatingRequests(long postId) {
        return List.of(
            post("/api/posts").contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"hi\"}"),
            delete("/api/posts/{id}", postId),
            post("/api/posts/{id}/like", postId),
            post("/api/users/follow").contentType(MediaType.APPLICATION_JSON).content("{\"following\":\"doc\"}"),
            delete("/api/users/follow").contentType(MediaType.APPLICATION_JSON).content("{\"following\":\"doc\"}"),
            put("/api/users/profile").contentType(MediaType.APPLICATION_JSON).content("{\"bio\":\"hacked\"}"),
            post("/api/users/logout")
        );
    }

    // 401: MISSING / INVALID / EXPIRED TOKEN

    @Test
    void missingToken_onEveryMutatingEndpoint_returns401() throws Exception {
        User doc = userRepo.save(new User("doc", passwordEncoder.encode("pw")));
        Post p   = postRepo.save(new Post("mine", LocalDateTime.now(), doc));

        for (RequestBuilder req : mutatingRequests(p.getId())) {
            mockMvc.perform(req)
                   .andExpect(status().isUnauthorized())
                   .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                   .andExpect(content().string("unauthenticated"));
        }
        // nothing changed
        assertEquals(1, postRepo.count());
        assertEquals(0, likeRepo.count());
        assertEquals(0, followRepo.count());
        assertNull(userRepo.findByUsername("doc").orElseThrow().getBio());
    }

    @Test
    void invalidToken_returns401() throws Exception {
        User doc = userRepo.save(new User("doc", passwordEncoder.encode("pw")));
        Post p   = postRepo.save(new Post("mine", LocalDateTime.now(), doc));

        for (String header : List.of("Bearer not-a-real-token", "Bearer ", "Basic ZG9jOnB3", "doc")) {
            mockMvc.perform(delete("/api/posts/{id}", p.getId()).header(HttpHeaders.AUTHORIZATION, header))
                   .andExpect(status().isUnauthorized());
        }
        assertTrue(postRepo.existsById(p.getId()));
    }

    @Test
    void expiredToken_returns401_andSessionIsRemoved() throws Exception {
        User doc = userRepo.save(new User("doc", passwordEncoder.encode("pw")));
        Instant past = Instant.now().minus(8, ChronoUnit.DAYS);
        sessionRepo.save(new Session(SessionService.hash("old-token"), doc, past, past.plus(7, ChronoUnit.DAYS)));

        mockMvc.perform(post("/api/posts")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer old-token")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"content\":\"too late\"}"))
               .andExpect(status().isUnauthorized());
        assertEquals(0, postRepo.count());
        assertTrue(sessionRepo.findByTokenHash(SessionService.hash("old-token")).isEmpty());
    }

    @Test
    void publicRead_withoutToken_ok_butWithInvalidToken_401() throws Exception {
        mockMvc.perform(get("/api/posts")).andExpect(status().isOk());
        mockMvc.perform(get("/api/posts").header(HttpHeaders.AUTHORIZATION, "Bearer nope"))
               .andExpect(status().isUnauthorized());
    }

    // 403: VALID TOKEN, SOMEONE ELSE'S RESOURCE

    @Test
    void deletingAnotherUsersPost_withValidToken_returns403() throws Exception {
        User doc = userRepo.save(new User("doc", passwordEncoder.encode("pw")));
        userRepo.save(new User("marty", passwordEncoder.encode("pw")));
        Post p = postRepo.save(new Post("doc's post", LocalDateTime.now(), doc));

        mockMvc.perform(delete("/api/posts/{id}", p.getId())
                    .header(HttpHeaders.AUTHORIZATION, loginBearer("marty", "pw")))
               .andExpect(status().isForbidden())
               .andExpect(content().string("unauthorized"));
        assertTrue(postRepo.existsById(p.getId()));
    }

    @Test
    void actingAsAnotherUserInBody_returns403() throws Exception {
        User doc = userRepo.save(new User("doc", passwordEncoder.encode("pw")));
        doc.setBio("original");
        userRepo.save(doc);
        userRepo.save(new User("marty", passwordEncoder.encode("pw")));
        userRepo.save(new User("biff", passwordEncoder.encode("pw")));
        String marty = loginBearer("marty", "pw");

        mockMvc.perform(put("/api/users/profile")
                    .header(HttpHeaders.AUTHORIZATION, marty)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"username\":\"doc\",\"bio\":\"hacked\"}"))
               .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/users/follow")
                    .header(HttpHeaders.AUTHORIZATION, marty)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"follower\":\"doc\",\"following\":\"biff\"}"))
               .andExpect(status().isForbidden());

        assertEquals("original", userRepo.findByUsername("doc").orElseThrow().getBio());
        assertEquals(0, followRepo.count());
    }

    // PASSWORDS

    @Test
    void register_storesBcryptHash_notPlainText() throws Exception {
        mockMvc.perform(post("/api/users/register")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(credentials("frodo", "ringbearer")))
               .andExpect(status().isOk())
               .andExpect(jsonPath("$.result").value("ok"))
               .andExpect(jsonPath("$.password").doesNotExist());

        String stored = userRepo.findByUsername("frodo").orElseThrow().getPassword();
        assertNotEquals("ringbearer", stored);
        assertTrue(stored.matches("^\\$2[aby]\\$\\d{2}\\$.{53}$"), "not a bcrypt hash: " + stored);
        assertTrue(passwordEncoder.matches("ringbearer", stored));

        // and the hashed password works for login
        loginBearer("frodo", "ringbearer");
    }

    @Test
    void register_blankPassword_returns400() throws Exception {
        mockMvc.perform(post("/api/users/register")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(credentials("frodo", "")))
               .andExpect(status().isBadRequest())
               .andExpect(jsonPath("$.result").value("invalid"));
        assertTrue(userRepo.findByUsername("frodo").isEmpty());
    }

    @Test
    void legacyPlainTextPassword_isUpgradedToBcryptOnLogin() throws Exception {
        userRepo.save(new User("sam", "potatoes")); // row from before hashing existed

        // wrong password: rejected, row untouched
        mockMvc.perform(post("/api/users/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(credentials("sam", "taters")))
               .andExpect(jsonPath("$.result").value("wrong-password"));
        assertEquals("potatoes", userRepo.findByUsername("sam").orElseThrow().getPassword());

        // right password: accepted and re-hashed
        loginBearer("sam", "potatoes");
        String stored = userRepo.findByUsername("sam").orElseThrow().getPassword();
        assertNotEquals("potatoes", stored);
        assertTrue(passwordEncoder.matches("potatoes", stored));

        // next login goes through bcrypt and still works
        loginBearer("sam", "potatoes");
    }

    // LOGOUT

    @Test
    void logout_invalidatesToken() throws Exception {
        userRepo.save(new User("doc", passwordEncoder.encode("pw")));
        String token = loginBearer("doc", "pw");

        // token works
        mockMvc.perform(post("/api/posts")
                    .header(HttpHeaders.AUTHORIZATION, token)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"content\":\"before logout\"}"))
               .andExpect(status().isOk());

        mockMvc.perform(post("/api/users/logout").header(HttpHeaders.AUTHORIZATION, token))
               .andExpect(status().isOk())
               .andExpect(content().string("logged-out"));

        // same token no longer works, and logging out twice is a 401 too
        mockMvc.perform(post("/api/posts")
                    .header(HttpHeaders.AUTHORIZATION, token)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"content\":\"after logout\"}"))
               .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/users/logout").header(HttpHeaders.AUTHORIZATION, token))
               .andExpect(status().isUnauthorized());
        assertEquals(1, postRepo.count());
    }

    @Test
    void logout_onlyEndsThatOneSession() throws Exception {
        userRepo.save(new User("doc", passwordEncoder.encode("pw")));
        String laptop = loginBearer("doc", "pw");
        String phone  = loginBearer("doc", "pw");
        assertNotEquals(laptop, phone);

        mockMvc.perform(post("/api/users/logout").header(HttpHeaders.AUTHORIZATION, laptop))
               .andExpect(status().isOk());
        mockMvc.perform(put("/api/users/profile")
                    .header(HttpHeaders.AUTHORIZATION, phone)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"bio\":\"still here\"}"))
               .andExpect(status().isOk());
    }

    // VIEWER FROM TOKEN

    @Test
    void feedLikeStatus_comesFromTokenUser() throws Exception {
        User doc   = userRepo.save(new User("doc", passwordEncoder.encode("pw")));
        userRepo.save(new User("marty", passwordEncoder.encode("pw")));
        Post p = postRepo.save(new Post("great scott", LocalDateTime.now(), doc));
        String marty = loginBearer("marty", "pw");

        mockMvc.perform(post("/api/posts/{id}/like", p.getId()).header(HttpHeaders.AUTHORIZATION, marty))
               .andExpect(content().string("liked"));

        // doc's feed, seen by marty (liked) and anonymously (not liked)
        mockMvc.perform(get("/api/posts/feed").param("username", "doc").header(HttpHeaders.AUTHORIZATION, marty))
               .andExpect(jsonPath("$[0].likedByUser").value(true))
               .andExpect(jsonPath("$[0].likes").value(1));
        mockMvc.perform(get("/api/posts/feed").param("username", "doc"))
               .andExpect(jsonPath("$[0].likedByUser").value(false));
    }
}
