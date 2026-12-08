package com.example.mono_backend.controllers;

import com.example.mono_backend.auth.BearerAuth;
import com.example.mono_backend.dto.PostRequest;
import com.example.mono_backend.dto.PostResponse;
import com.example.mono_backend.model.Like;
import com.example.mono_backend.model.Post;
import com.example.mono_backend.model.User;
import com.example.mono_backend.repository.LikeRepository;
import com.example.mono_backend.repository.PostRepository;
import com.example.mono_backend.repository.UserRepository;
import com.example.mono_backend.service.FollowService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

// controller for handling posts
// allows creating posts, liking/unliking, fetching posts, and managing feeds
// endpoints that change data need "Authorization: Bearer <token>"; the acting user comes from the token

@CrossOrigin(origins = "http://localhost:3000") // allow frontend requests
@RestController
@RequestMapping("/api/posts")
public class PostController {

    @Autowired
    private PostRepository postRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private LikeRepository likeRepository;

    @Autowired
    private FollowService followService;

    @Autowired
    private BearerAuth bearerAuth;

    // create a new post as the logged-in user
    @PostMapping
    public ResponseEntity<String> createPost(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
            @RequestBody PostRequest req) {
        User me = bearerAuth.require(auth);
        // create and save new post
        Post p = new Post(req.getContent(), LocalDateTime.now(), me);
        postRepository.save(p);
        return ResponseEntity.ok("post-created");
    }

    // toggle like/unlike on a post as the logged-in user
    @PostMapping("/{id}/like")
    public ResponseEntity<String> toggleLike(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
            @PathVariable Long id) {
        User me = bearerAuth.require(auth);

        // find post
        var optPost = postRepository.findById(id);
        if (optPost.isEmpty()) {
            return ResponseEntity
                    .status(HttpStatus.NOT_FOUND)
                    .body("post-not-found");
        }
        Post post = optPost.get();

        // prevent self-liking
        if (post.getAuthor().getUsername().equals(me.getUsername())) {
            return ResponseEntity
                    .status(HttpStatus.BAD_REQUEST)
                    .body("cannot-like-own-post");
        }

        // toggle like status
        var existing = likeRepository.findByUserAndPost(me, post);
        if (existing.isPresent()) {
            // unlike
            likeRepository.delete(existing.get());
            post.setLikes((int) likeRepository.countByPost(post));
            postRepository.save(post);
            return ResponseEntity.ok("unliked");
        } else {
            // like
            likeRepository.save(new Like(me, post));
            post.setLikes((int) likeRepository.countByPost(post));
            postRepository.save(post);
            return ResponseEntity.ok("liked");
        }
    }

    // get posts - either all posts or posts by specific user
    // like status is computed for the logged-in viewer if a token is sent
    @GetMapping
    public List<PostResponse> getPosts(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
            @RequestParam(required = false) String username // filter by author
    ) {
        List<Post> posts;
        if (username != null && !username.isBlank()) {
            // get posts by specific user
            posts = postRepository.findByAuthor_Username(username);
        } else {
            // get all posts
            posts = postRepository.findAll();
        }

        // viewer for like status calculation (null when anonymous)
        User finalViewerUser = bearerAuth.optional(auth).orElse(null);

        // convert to response DTOs with like status
        return posts.stream()
                .map(post -> {
                    boolean likedByUser = false;
                    if (finalViewerUser != null) {
                        likedByUser = likeRepository.findByUserAndPost(finalViewerUser, post).isPresent();
                    }
                    return new PostResponse(
                            post.getId(),
                            post.getAuthor().getUsername(),
                            post.getContent(),
                            post.getLikes(),
                            post.getTimestamp(),
                            likedByUser
                    );
                })
                .toList();
    }

    // get personalized feed for user (posts from followed users + own posts)
    // like status is computed for the logged-in viewer if a token is sent
    @GetMapping("/feed")
    public List<PostResponse> getFeed(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
            @RequestParam String username) {
        User viewer = bearerAuth.optional(auth).orElse(null);
        User me = userRepository.findByUsername(username).orElse(null);
        if (me == null) {
            return List.of(); // return empty feed for unknown user
        }

        // get users this user follows + self
        Set<String> follows = followService.getFollowing(username);
        follows.add(username); // include own posts

        // find all users to include in feed
        List<User> authors = userRepository.findAll().stream()
                .filter(u -> follows.contains(u.getUsername()))
                .toList();

        // get posts from these authors, newest first, limit to 20
        return postRepository
                .findAllByAuthorInOrderByTimestampDesc(authors)
                .stream()
                .limit(20)
                .map(post -> {
                    boolean likedByMe = viewer != null
                            && likeRepository.findByUserAndPost(viewer, post).isPresent();
                    return new PostResponse(
                            post.getId(),
                            post.getAuthor().getUsername(),
                            post.getContent(),
                            post.getLikes(),
                            post.getTimestamp(),
                            likedByMe
                    );
                })
                .toList();
    }

    // get IDs of posts liked by a user
    @GetMapping("/liked-ids")
    public List<Long> getLikedPostIds(@RequestParam String username) {
        User user = userRepository.findByUsername(username).orElse(null);
        if (user == null) {
            return List.of();
        }
        return likeRepository.findAllByUser(user)
                .stream()
                .map(like -> like.getPost().getId())
                .toList();
    }

    // delete a post (only by its author)
    @DeleteMapping("/{id}")
    public ResponseEntity<String> deletePost(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
            @PathVariable Long id) {
        User me = bearerAuth.require(auth);

        // find post
        var optPost = postRepository.findById(id);
        if (optPost.isEmpty()) {
            return ResponseEntity
                    .status(HttpStatus.NOT_FOUND)
                    .body("post-not-found");
        }
        Post post = optPost.get();

        // verify ownership
        if (!post.getAuthor().getId().equals(me.getId())) {
            return ResponseEntity
                    .status(HttpStatus.FORBIDDEN)
                    .body("unauthorized");
        }

        // delete associated likes first, then post
        likeRepository.deleteAll(likeRepository.findAllByPost(post));
        postRepository.delete(post);
        return ResponseEntity.ok("deleted");
    }
}
