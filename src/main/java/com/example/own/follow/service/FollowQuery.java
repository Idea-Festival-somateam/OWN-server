package com.example.own.follow.service;

import com.example.own.follow.repository.FollowRepository;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 다른 도메인이 쓰는 팔로우 수와 팔로우 여부 (PRD BR-27). 프로필(GET /v1/me, GET /v1/users/{userId})에서 쓴다.
 * 수는 차단과 상관없이 그대로 센다. 차단하면 둘 사이의 팔로우는 이미 끊겨 있다 (BR-25).
 */
@Component
@Transactional(readOnly = true)
public class FollowQuery {

    private final FollowRepository followRepository;

    public FollowQuery(FollowRepository followRepository) {
        this.followRepository = followRepository;
    }

    public long countFollowers(long userId) {
        return followRepository.countFollowers(userId);
    }

    /** userId의 팔로워 전부 */
    public Set<Long> followerIds(long userId) {
        return followRepository.findFollowerIds(userId);
    }

    public long countFollowings(long userId) {
        return followRepository.countFollowings(userId);
    }

    /** followerId가 targetId를 팔로우 중이면 true. followerId가 null(로그인 안 함)이거나 같은 사람이면 false. */
    public boolean isFollowing(Long followerId, long targetId) {
        if (followerId == null || followerId == targetId) {
            return false;
        }
        return followRepository.existsFollow(followerId, targetId);
    }
}
