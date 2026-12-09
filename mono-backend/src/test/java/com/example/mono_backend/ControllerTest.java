// CONTROLLER TESTS
// comprehensive tests for controller endpoints
package com.example.mono_backend;

import com.example.mono_backend.model.Post;
import com.example.mono_backend.model.User;
import com.example.mono_backend.repository.FollowRepository;
import com.example.mono_backend.repository.LikeRepository;
import com.example.mono_backend.repository.PostRepository;
import com.example.mono_backend.repository.SessionRepository;
import com.example.mono_backend.repository.UserRepository;
import com.example.mono_backend.service.SessionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase.Replace;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@ActiveProfiles("test")                           // use test configuration
@AutoConfigureMockMvc                             // auto-configure MockMvc
@AutoConfigureTestDatabase(replace = Replace.ANY) // use h2 for tests
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD) // clean db after each test
class ControllerTest {

    @Autowired MockMvc        mockMvc;    // for making HTTP requests
    @Autowired UserRepository userRepo;   // for test data setup
    @Autowired PostRepository postRepo;   // for test data setup
    @Autowired SessionRepository sessionRepo; // for test data setup
    @Autowired LikeRepository    likeRepo;    // for test data setup
    @Autowired FollowRepository  followRepo;  // for test data setup
    @Autowired SessionService sessionService; // to log test users in

    @BeforeEach
    void purge() {
        // clean database before each test
        sessionRepo.deleteAll();
        likeRepo.deleteAll();
        followRepo.deleteAll();
        postRepo.deleteAll();
        userRepo.deleteAll();
    }

    // "Bearer <token>" for a fresh session of this user
    private String bearer(User u) {
        return "Bearer " + sessionService.createSession(u);
    }

    @Test
    void testCreatePost() throws Exception {
        // Test: Verify that a valid user can successfully create a new post
        // create a user and then create a post
        User u = userRepo.save(new User("test", "test123"));
        // perform the post request to create a new post
        mockMvc.perform(post("/api/posts")
                .header(HttpHeaders.AUTHORIZATION, bearer(u))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"content":"testing post creation"}
                    """))
               .andExpect(status().isOk())
               .andExpect(content().string("post-created"));
    }

    @Test
    void testCreatePost_withoutToken_returns401() throws Exception {
        // Test: Verify that creating a post without a token returns 401, even if the body names a real user
        userRepo.save(new User("ghost", "pw"));
        mockMvc.perform(post("/api/posts")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"username":"ghost","content":"👻"}
                    """))
               .andExpect(status().isUnauthorized())
               .andExpect(content().string("unauthenticated"));
        assertEquals(0, postRepo.count());
    }

    @Test
    void testDeletePost() throws Exception {
        // Test: Verify that a user can successfully delete their own post
        // create a user and a post
        User u = userRepo.save(new User("test", "test123"));
        Post p = postRepo.save(new Post("bye", LocalDateTime.now(), u));
        // perform the delete request
        mockMvc.perform(delete("/api/posts/{id}", p.getId())
                .header(HttpHeaders.AUTHORIZATION, bearer(u)))
               .andExpect(status().isOk())
               .andExpect(content().string("deleted"));
    }

    @Test
    void testDeletePost_wrongOwner_returns403() throws Exception {
        // Test: Verify that a user cannot delete another user's post (returns 403 Forbidden)
        // create two users and a post by one of them
        User doc = userRepo.save(new User("doc","pw"));
        User marty = userRepo.save(new User("marty","pw"));
        Post p = postRepo.save(new Post("secret", LocalDateTime.now(), doc));
        // try to delete the post with the other user's valid token
        mockMvc.perform(delete("/api/posts/{id}", p.getId())
                .header(HttpHeaders.AUTHORIZATION, bearer(marty)))
               .andExpect(status().isForbidden())
               .andExpect(content().string("unauthorized"));
    }

    @Test
    void testGetPosts() throws Exception {
        // Test: Verify that posts can be retrieved for a specific user
        // create a user and a post
        User u = userRepo.save(new User("marty", "pw"));
        postRepo.save(new Post("hello", LocalDateTime.now(), u));
        // create another post by the same user
        mockMvc.perform(get("/api/posts")
                .header(HttpHeaders.AUTHORIZATION, bearer(u))
                .param("username","marty"))
               .andExpect(status().isOk())
               .andExpect(jsonPath("$").isArray())
               .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void testLikeAndUnlikePost() throws Exception {
        // Test: Verify that users can like and unlike posts (toggle functionality)
        // create a user and a post
        User author = userRepo.save(new User("doc","pw"));
        User liker  = userRepo.save(new User("marty","pw"));
        Post p      = postRepo.save(new Post("hey there", LocalDateTime.now(), author));
        String token = bearer(liker);
        // like the post
        mockMvc.perform(post("/api/posts/{id}/like", p.getId())
                .header(HttpHeaders.AUTHORIZATION, token))
               .andExpect(status().isOk())
               .andExpect(content().string("liked"));
        // liking again toggles back to unliked
        mockMvc.perform(post("/api/posts/{id}/like", p.getId())
                .header(HttpHeaders.AUTHORIZATION, token))
               .andExpect(status().isOk())
               .andExpect(content().string("unliked"));
    }

    @Test
    void testCannotLikeOwnPost_returns400() throws Exception { 
        // Test: Verify that users cannot like their own posts (returns 400 Bad Request)
        // create a user and a post by that user
        User u = userRepo.save(new User("travis","pw"));
        Post p = postRepo.save(new Post("brooklyn", LocalDateTime.now(), u));
        // try to like the post with the same user
        mockMvc.perform(post("/api/posts/{id}/like", p.getId())
                .header(HttpHeaders.AUTHORIZATION, bearer(u)))
               .andExpect(status().isBadRequest())
               .andExpect(content().string("cannot-like-own-post"));
    }

      @Test
      void testGetFeed_onlyFollowedAndSelf() throws Exception {
        // Test: Verify that feed returns only posts from followed users and the user's own posts
        // create users and posts
        User rick   = userRepo.save(new User("rick",   "pw"));      
        User travis = userRepo.save(new User("travis", "pw"));      
        User holly  = userRepo.save(new User("holly",  "pw"));    
        // create posts by these users
        Post t1 = postRepo.save(new Post("you talkin' to me?",   LocalDateTime.now().minusMinutes(2), travis));
        Post r1 = postRepo.save(new Post("here's looking at you, kid", LocalDateTime.now().minusMinutes(1), rick));
        Post h1 = postRepo.save(new Post("i want to be alone",   LocalDateTime.now(), holly));
        // rick follows travis
        mockMvc.perform(post("/api/users/follow")
          .header(HttpHeaders.AUTHORIZATION, bearer(rick))
          .contentType(MediaType.APPLICATION_JSON)
          .content(""" 
            {"following":"travis"} 
          """))
          .andExpect(status().isOk());
        // rick's feed: own posts + travis, not holly
        mockMvc.perform(get("/api/posts/feed")
          .param("username","rick"))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$").isArray())
          .andExpect(jsonPath("$.length()").value(2))
          .andExpect(jsonPath("$[0].id").value(r1.getId()))
          .andExpect(jsonPath("$[1].id").value(t1.getId()));
      }

      @Test
      void testGetLikedIds() throws Exception {
        // Test: Verify that the endpoint returns correct IDs of posts liked by a user
        // create users and posts
        User norman = userRepo.save(new User("norman","pw"));
        User holly  = userRepo.save(new User("holly", "pw"));
        Post h1 = postRepo.save(new Post("i want to be alone", LocalDateTime.now(), holly));
        Post h2 = postRepo.save(new Post("anyone who ever gave you confidence is a damned fool", LocalDateTime.now(), holly));
        // norman likes both posts
        String token = bearer(norman);
        for (Post p : List.of(h1, h2)) {
          mockMvc.perform(post("/api/posts/{id}/like", p.getId())
            .header(HttpHeaders.AUTHORIZATION, token))
            .andExpect(status().isOk());
        }
        // get liked post IDs for norman
        mockMvc.perform(get("/api/posts/liked-ids")
          .param("username","norman"))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$").isArray())
          .andExpect(jsonPath("$.length()").value(2))
          .andExpect(jsonPath("$[?(@ == " + h1.getId() + ")]").exists())
          .andExpect(jsonPath("$[?(@ == " + h2.getId() + ")]").exists());
      }

      @Test
      void testGetAllPosts_noParams_returnsAllPosts() throws Exception {
        // Test: Verify that calling GET /api/posts without parameters returns all posts
        User a = userRepo.save(new User("travis","pw"));
        User b = userRepo.save(new User("holly", "pw"));
        postRepo.save(new Post("A", LocalDateTime.now().minusMinutes(2), a));
        postRepo.save(new Post("B", LocalDateTime.now().minusMinutes(1), b));
        mockMvc.perform(get("/api/posts"))
              .andExpect(status().isOk())
              .andExpect(jsonPath("$").isArray())
              .andExpect(jsonPath("$.length()").value(2))
              .andExpect(jsonPath("$[0].content").value("A"))
              .andExpect(jsonPath("$[1].content").value("B"));
      }

      @Test
      void testGetPosts_onlyViewer_computesLikedByUser() throws Exception {
        // Test: Verify that the likedByUser field is computed for the viewer behind the token
        User u = userRepo.save(new User("norman","pw"));
        Post p = postRepo.save(new Post("aaa", LocalDateTime.now(), u));
        // norman likes his own post? should be prevented by the code, so no like in DB:
        mockMvc.perform(get("/api/posts").header(HttpHeaders.AUTHORIZATION, bearer(u)))
              .andExpect(status().isOk())
              .andExpect(jsonPath("$[0].likedByUser").value(false));
      }

      @Test
      void testRegisterUser_success() throws Exception {
        // Test: Verify that a new user can register successfully
          mockMvc.perform(post("/api/users/register")
                  .contentType(MediaType.APPLICATION_JSON)
                  .content("""
                      {"username":"frodo","password":"ringbearer"}
                  """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("ok"))
                .andExpect(jsonPath("$.username").value("frodo"))
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.password").doesNotExist());
      }

      @Test
      void testRegisterUser_duplicateUsername_returnsTaken() throws Exception {
          // Test: Verify that registering with an existing username returns "taken"
          userRepo.save(new User("samwise", "gardener"));
          mockMvc.perform(post("/api/users/register")
                  .contentType(MediaType.APPLICATION_JSON)
                  .content("""
                      {"username":"samwise","password":"gardener"}
                  """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("taken"))
                .andExpect(jsonPath("$.token").doesNotExist());
      }

      @Test
      void testLoginUser_success() throws Exception {
          // Test: Verify that a user can log in with correct credentials
          userRepo.save(new User("aragorn", "anduril"));
          mockMvc.perform(post("/api/users/login")
                  .contentType(MediaType.APPLICATION_JSON)
                  .content("""
                      {"username":"aragorn","password":"anduril"}
                  """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("ok"))
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.password").doesNotExist());
      }

      @Test
      void testLoginUser_wrongPassword() throws Exception {
          // Test: Verify that logging in with a wrong password returns "wrong-password"
          userRepo.save(new User("gimli", "axe"));
          mockMvc.perform(post("/api/users/login")
                  .contentType(MediaType.APPLICATION_JSON)
                  .content("""
                      {"username":"gimli","password":"wrong"}
                  """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("wrong-password"))
                .andExpect(jsonPath("$.token").doesNotExist());
      }

      @Test
      void testLoginUser_notFound() throws Exception { 
          // Test: Verify that logging in with a non-existing user returns "not-found"
          mockMvc.perform(post("/api/users/login")
                  .contentType(MediaType.APPLICATION_JSON)
                  .content("""
                      {"username":"sauron","password":"darkness"}
                  """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("not-found"));
      }

      @Test
      void testUpdateUserProfile_success() throws Exception {
          // Test: Verify that a user can update their profile successfully
          User u = userRepo.save(new User("legolas", "elf"));
          mockMvc.perform(put("/api/users/profile")
                  .header(HttpHeaders.AUTHORIZATION, bearer(u))
                  .contentType(MediaType.APPLICATION_JSON)
                  .content("""
                      {"username":"legolas","fullName":"Legolas Greenleaf","bio":"Prince of the Woodland Realm"}
                  """))
                .andExpect(status().isOk())
                .andExpect(content().string("updated"));
          assertEquals("Legolas Greenleaf",
                  userRepo.findByUsername("legolas").orElseThrow().getFullName());
      }

      @Test
      void testUpdateUserProfile_emailIsTrimmed_andEmptyEmailIsStoredAsNull() throws Exception {
          // Test: Verify that e-mails are trimmed and that several users can save an empty e-mail
          // (used to be a 500: "" violated the unique constraint for the second user)
          User a = userRepo.save(new User("merry", "pw"));
          User b = userRepo.save(new User("pippin", "pw"));
          for (User u : List.of(a, b)) {
              mockMvc.perform(put("/api/users/profile")
                      .header(HttpHeaders.AUTHORIZATION, bearer(u))
                      .contentType(MediaType.APPLICATION_JSON)
                      .content("{\"email\":\"   \",\"bio\":\"hobbit\"}"))
                    .andExpect(status().isOk())
                    .andExpect(content().string("updated"));
              assertNull(userRepo.findByUsername(u.getUsername()).orElseThrow().getEmail());
          }
          mockMvc.perform(put("/api/users/profile")
                  .header(HttpHeaders.AUTHORIZATION, bearer(a))
                  .contentType(MediaType.APPLICATION_JSON)
                  .content("{\"email\":\"  merry@shire.me  \"}"))
                .andExpect(status().isOk());
          assertEquals("merry@shire.me", userRepo.findByUsername("merry").orElseThrow().getEmail());
      }

      @Test
      void testUpdateUserProfile_emailOfAnotherUser_returns409() throws Exception {
          // Test: Verify that taking another user's e-mail returns 409 instead of a 500
          User frodo = new User("frodo", "pw");
          frodo.setEmail("frodo@shire.me");
          userRepo.save(frodo);
          User sam = userRepo.save(new User("sam", "pw"));

          mockMvc.perform(put("/api/users/profile")
                  .header(HttpHeaders.AUTHORIZATION, bearer(sam))
                  .contentType(MediaType.APPLICATION_JSON)
                  .content("{\"email\":\" Frodo@Shire.me \",\"bio\":\"gardener\"}"))
                .andExpect(status().isConflict())
                .andExpect(content().string("email-taken"));
          User samAfter = userRepo.findByUsername("sam").orElseThrow();
          assertNull(samAfter.getEmail());
          assertNull(samAfter.getBio()); // nothing saved

          // saving your own e-mail again is fine
          mockMvc.perform(put("/api/users/profile")
                  .header(HttpHeaders.AUTHORIZATION, bearer(userRepo.findByUsername("frodo").orElseThrow()))
                  .contentType(MediaType.APPLICATION_JSON)
                  .content("{\"email\":\"frodo@shire.me\"}"))
                .andExpect(status().isOk());
      }

      @Test
      void testGetUserProfile_success() throws Exception {
          // Test: Verify that a user's profile can be retrieved successfully
          User u = new User("galadriel", "mirror");
          u.setFullName("Lady Galadriel");
          u.setEmail("galadriel@lorien.org");
          u.setBio("Bearer of Nenya");
          u = userRepo.save(u);
          // the owner sees everything, including the e-mail
          mockMvc.perform(get("/api/users/profile")
                  .header(HttpHeaders.AUTHORIZATION, bearer(u))
                  .param("username", "galadriel"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Lady Galadriel"))
                .andExpect(jsonPath("$.email").value("galadriel@lorien.org"))
                .andExpect(jsonPath("$.bio").value("Bearer of Nenya"));
      }

      @Test
      void testGetUserProfile_emailHiddenFromOthersAndAnonymous() throws Exception {
          // Test: Verify that the e-mail is only returned to the profile's owner
          User u = new User("galadriel", "mirror");
          u.setFullName("Lady Galadriel");
          u.setEmail("galadriel@lorien.org");
          u.setBio("Bearer of Nenya");
          userRepo.save(u);
          User other = userRepo.save(new User("gimli", "axe"));

          // another logged-in user
          mockMvc.perform(get("/api/users/profile")
                  .header(HttpHeaders.AUTHORIZATION, bearer(other))
                  .param("username", "galadriel"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Lady Galadriel"))
                .andExpect(jsonPath("$.bio").value("Bearer of Nenya"))
                .andExpect(jsonPath("$.email").doesNotExist());
          // no token at all
          mockMvc.perform(get("/api/users/profile").param("username", "galadriel"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Lady Galadriel"))
                .andExpect(jsonPath("$.email").doesNotExist());
          // an invalid token is still a 401, like on the other read endpoints
          mockMvc.perform(get("/api/users/profile")
                  .header(HttpHeaders.AUTHORIZATION, "Bearer nope")
                  .param("username", "galadriel"))
                .andExpect(status().isUnauthorized());
      }

      @Test
      void testUserExists_true_and_false() throws Exception {
          // Test: Verify that the exists endpoint correctly identifies existing and non-existing users
          userRepo.save(new User("boromir", "gondor"));
          mockMvc.perform(get("/api/users/exists").param("username", "boromir"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.exists").value(true));
          mockMvc.perform(get("/api/users/exists").param("username", "gollum"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.exists").value(false));
      }

      
      @Test
      void testFollowAndUnfollowEndpoints() throws Exception {
        // Test: Verify that users can follow and unfollow other users successfully
        User rocky = userRepo.save(new User("rocky","pw"));
        userRepo.save(new User("adrian","pw"));
        String token = bearer(rocky);
        // follow
        mockMvc.perform(post("/api/users/follow")
                .header(HttpHeaders.AUTHORIZATION, token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"following\":\"adrian\"}"))
              .andExpect(status().isOk())
              .andExpect(content().string("ok"));
        assertTrue(
                followRepo.findByFollowerAndFollowing("rocky", "adrian").isPresent());
        // unfollow
        mockMvc.perform(delete("/api/users/follow")
                .header(HttpHeaders.AUTHORIZATION, token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"following\":\"adrian\"}"))
              .andExpect(status().isOk())
              .andExpect(content().string("ok"));
        assertTrue(
                followRepo.findByFollowerAndFollowing("rocky", "adrian").isEmpty());
      }

      @Test
      void testFollowUnknownUser_returns404() throws Exception {
        // Test: Verify that following a username that does not exist returns 404 and stores nothing
        User rocky = userRepo.save(new User("rocky","pw"));
        mockMvc.perform(post("/api/users/follow")
                .header(HttpHeaders.AUTHORIZATION, bearer(rocky))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"following\":\"apollo\"}"))
              .andExpect(status().isNotFound())
              .andExpect(content().string("user-not-found"));
        assertEquals(0, followRepo.count());
      }

      @Test
      void testGetFeed_unknownUser_emptyList() throws Exception {
        // Test: Verify that requesting feed for non-existent user returns empty list
        mockMvc.perform(get("/api/posts/feed").param("username","ghostface"))
              .andExpect(status().isOk())
              .andExpect(jsonPath("$").isArray())
              .andExpect(jsonPath("$.length()").value(0));
      }

      @Test
      void testDeleteNonexistentPost_returns404() throws Exception {
        // Test: Verify that attempting to delete a non-existent post returns 404
        // try to delete a post that does not exist
        // this should return a 404 status with a specific message
        User anyone = userRepo.save(new User("anyone", "pw"));
        mockMvc.perform(delete("/api/posts/{id}", 999L)
          .header(HttpHeaders.AUTHORIZATION, bearer(anyone)))
          .andExpect(status().isNotFound())
          .andExpect(content().string("post-not-found"));
      }

      @Test
      void testGetPosts_unknownAuthor_emptyArray() throws Exception {
        // Test: Verify that requesting posts from non-existent user returns empty array
        // try to get posts by a user that does not exist
        mockMvc.perform(get("/api/posts")
          .param("username","ghostface")) 
          .andExpect(status().isOk())
          .andExpect(jsonPath("$").isArray())
          .andExpect(jsonPath("$.length()").value(0));
      }
}
