package com.example.own.post.domain;

import com.example.own.global.error.ErrorCode;
import java.time.Instant;
import java.util.Optional;

/**
 * 참가 신청이 막히는 이유 (PRD BR-09 순서, contracts/api/03-posts.md joinable).
 * 상세 조회가 신청 버튼을 켜고 끌 때 쓴다. 지금은 모집글 자체로 알 수 있는 것만 본다.
 * 신청자의 수준·성별·나이 조건, 차단, 이미 확정된 참가는 참가 신청 검증(#58)을 만들 때 같은 순서로 더한다.
 */
public final class JoinCheck {

    private JoinCheck() {
    }

    /**
     * @param viewerId 보는 사람. 로그인하지 않았으면 null
     * @return 신청할 수 없는 이유(참가 신청 에러 코드). 신청할 수 있으면 비어 있다
     */
    public static Optional<ErrorCode> blockedBy(Post post, Long viewerId, Instant now) {
        // 종료 시간이 지났으면 자동 종료 전이라도 신청할 수 없다 (BR-08)
        if (post.getStatus() != PostStatus.OPEN || post.isEnded(now)) {
            return Optional.of(ErrorCode.POST_NOT_OPEN);
        }
        if (!now.isBefore(post.getDeadlineAt())) {
            return Optional.of(ErrorCode.DEADLINE_PASSED);
        }
        if (viewerId != null && viewerId.equals(post.getAuthorId())) {
            return Optional.of(ErrorCode.OWN_POST);
        }
        if (post.getConfirmedCount() >= post.getCapacity()) {
            return Optional.of(ErrorCode.CAPACITY_FULL);
        }
        return Optional.empty();
    }
}
