package com.example.own.follow.service;

import com.example.own.block.service.BlockQuery;
import com.example.own.follow.domain.Follow;
import com.example.own.follow.dto.FollowResponse;
import com.example.own.follow.repository.FollowRepository;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.global.persistence.DeadlockRetry;
import com.example.own.user.domain.User;
import com.example.own.user.repository.UserRepository;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * 팔로우와 팔로우 취소 (PRD FR-PROF-06, BR-27, BR-25, contracts/api/02-profile.md).
 * 팔로우했다는 알림은 보내지 않는다 (BR-27).
 */
@Service
public class FollowService {

    private final FollowRepository followRepository;
    private final UserRepository userRepository;
    private final BlockQuery blockQuery;
    private final Clock clock;

    public FollowService(FollowRepository followRepository, UserRepository userRepository, BlockQuery blockQuery,
                         Clock clock) {
        this.followRepository = followRepository;
        this.userRepository = userRepository;
        this.blockQuery = blockQuery;
        this.clock = clock;
    }

    /**
     * 팔로우한다. 이미 팔로우 중이면 같은 결과를 돌려준다.
     *
     * <p>트랜잭션을 걸지 않았다. 단계마다 따로 커밋해야 차단과 동시에 와도 팔로우가 남지 않는다.
     * 차단은 차단을 저장한 뒤 팔로우를 지우고({@link #cutBetween}), 팔로우는 저장한 뒤 차단을 다시 확인한다.
     * 어느 순서로 겹쳐도 한쪽이 다른 쪽의 결과를 보게 된다. 같은 팔로우 요청 둘이 동시에 오면 하나는 유니크 제약에 걸리는데,
     * 그건 이미 팔로우된 것이라 같은 결과로 끝낸다.
     *
     * @param followerId Access 토큰의 사용자 ID
     * @param targetId   팔로우할 사람
     * @throws BusinessException CANNOT_FOLLOW_SELF: 자기 자신. USER_NOT_FOUND: 상대가 없거나 토큰의 회원이 DB에 없을 때.
     *                           BLOCKED_USER: 어느 쪽으로든 차단 관계일 때
     */
    public FollowResponse follow(long followerId, long targetId) {
        if (followerId == targetId) {
            throw new BusinessException(ErrorCode.CANNOT_FOLLOW_SELF);
        }
        User target = userRepository.findById(targetId)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        User follower = userRepository.findById(followerId)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        if (blockQuery.isBlockedBetween(followerId, targetId)) {
            throw new BusinessException(ErrorCode.BLOCKED_USER);
        }
        if (!followRepository.existsFollow(followerId, targetId)) {
            try {
                DeadlockRetry.run(() -> followRepository.saveAndFlush(
                        new Follow(follower, target, clock.instant().truncatedTo(ChronoUnit.SECONDS))));
            } catch (DataIntegrityViolationException e) {
                // 그 사이 같은 팔로우가 먼저 저장됐다. 지금은 없다면 차단이 그 팔로우를 지운 것이니 차단으로 거절하고,
                // 차단도 아니면 원래 오류를 그대로 던진다
                if (!followRepository.existsFollow(followerId, targetId)) {
                    if (blockQuery.isBlockedBetween(followerId, targetId)) {
                        throw new BusinessException(ErrorCode.BLOCKED_USER);
                    }
                    throw e;
                }
            }
        }
        // 저장한 뒤 다시 본다. 그 사이 차단이 저장됐으면 방금 팔로우를 지우고 거절한다
        if (blockQuery.isBlockedBetween(followerId, targetId)) {
            cutBetween(followerId, targetId);
            throw new BusinessException(ErrorCode.BLOCKED_USER);
        }
        return new FollowResponse(targetId, true, followRepository.countFollowers(targetId));
    }

    /** 팔로우를 취소한다. 팔로우하지 않은 상대(없는 사용자, 자기 자신 포함)여도 같은 결과를 돌려준다. */
    public FollowResponse unfollow(long followerId, long targetId) {
        DeadlockRetry.run(() -> followRepository.deleteFollow(followerId, targetId));
        return new FollowResponse(targetId, false, followRepository.countFollowers(targetId));
    }

    /**
     * 두 사람 사이의 팔로우를 양쪽 모두 끊는다. 차단할 때 차단을 저장한 다음에 부른다 (BR-25).
     * 저장한 다음에 불러야 동시에 들어온 팔로우가 남지 않는다 ({@link #follow} 참고).
     * 교착이면 다시 하므로 다른 트랜잭션 안에서 부르지 않는다.
     */
    public void cutBetween(long userId, long otherId) {
        DeadlockRetry.run(() -> followRepository.deleteBetween(userId, otherId));
    }
}
