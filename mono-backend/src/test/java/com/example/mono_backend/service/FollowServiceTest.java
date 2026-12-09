// FOLLOW SERVICE UNIT TESTS
// no spring context, repository is a mockito mock
package com.example.mono_backend.service;

import com.example.mono_backend.model.Follow;
import com.example.mono_backend.repository.FollowRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class FollowServiceTest {

    @Mock FollowRepository followRepository;
    @InjectMocks FollowService followService;

    @Test
    void follow_newRelationship_isSaved() {
        when(followRepository.findByFollowerAndFollowing("rick", "travis")).thenReturn(Optional.empty());

        followService.follow("rick", "travis");

        verify(followRepository).save(argThat(f ->
            f.getFollower().equals("rick") && f.getFollowing().equals("travis")));
    }

    @Test
    void follow_existingRelationship_isNotSavedAgain() {
        when(followRepository.findByFollowerAndFollowing("rick", "travis"))
            .thenReturn(Optional.of(new Follow("rick", "travis")));

        followService.follow("rick", "travis");

        verify(followRepository, never()).save(any());
    }

    @Test
    void follow_self_isIgnored() {
        followService.follow("rick", "rick");

        verifyNoInteractions(followRepository);
    }

    @Test
    void unfollow_existingRelationship_isDeleted() {
        Follow f = new Follow("rick", "travis");
        when(followRepository.findByFollowerAndFollowing("rick", "travis")).thenReturn(Optional.of(f));

        followService.unfollow("rick", "travis");

        verify(followRepository).delete(f);
    }

    @Test
    void unfollow_missingRelationship_doesNothing() {
        when(followRepository.findByFollowerAndFollowing("rick", "travis")).thenReturn(Optional.empty());

        followService.unfollow("rick", "travis");

        verify(followRepository, never()).delete(any());
    }

    @Test
    void getFollowers_returnsFollowerNames() {
        when(followRepository.findByFollowing("holly")).thenReturn(List.of(
            new Follow("rick", "holly"), new Follow("travis", "holly")));

        assertEquals(Set.of("rick", "travis"), followService.getFollowers("holly"));
    }

    @Test
    void getFollowing_returnsFollowedNames() {
        when(followRepository.findByFollower("rick")).thenReturn(List.of(
            new Follow("rick", "travis"), new Follow("rick", "holly")));

        assertEquals(Set.of("travis", "holly"), followService.getFollowing("rick"));
    }

    @Test
    void getFollowing_isMutable_soFeedCanAddSelf() {
        // PostController#getFeed adds the user's own name to this set
        when(followRepository.findByFollower("rick")).thenReturn(List.of());

        Set<String> following = followService.getFollowing("rick");
        assertDoesNotThrow(() -> following.add("rick"));
    }
}
