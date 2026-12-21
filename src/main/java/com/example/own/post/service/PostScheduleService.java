package com.example.own.post.service;

import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostPolicy;
import com.example.own.post.domain.PostStatus;
import com.example.own.post.dto.PostDetailResponse;
import com.example.own.post.dto.PostScheduleRequest;
import com.example.own.post.dto.PostScheduleResponse;
import com.example.own.post.repository.PostRepository;
import com.example.own.user.domain.User;
import com.example.own.user.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 일정 변경 (FR-POST-10, BR-05). 모임이 종료되기 전까지, 시작한 뒤에도 바꿀 수 있다.
 * TODO 확정 참가자 전원에게 SCHEDULE_CHANGED 알림 (알림 만들기 메서드가 생기면 연결한다)
 */
@Service
public class PostScheduleService {

    private final PostRepository posts;
    private final UserRepository users;
    private final Clock clock;

    PostScheduleService(PostRepository posts, UserRepository users, Clock clock) {
        this.posts = posts;
        this.users = users;
        this.clock = clock;
    }

    /** @param userId 인증 토큰에서 꺼낸 사용자 ID */
    @Transactional
    public PostScheduleResponse change(long postId, long userId, PostScheduleRequest request) {
        // 상태 전이가 다른 요청과 겹치지 않게 모집글 행을 먼저 잠근다 (PRD 13장)
        Post post = posts.findByIdForUpdate(postId)
                .orElseThrow(() -> new BusinessException(ErrorCode.POST_NOT_FOUND));
        if (!post.getAuthorId().equals(userId)) {
            throw new BusinessException(ErrorCode.NOT_POST_AUTHOR);
        }
        Instant now = clock.instant();
        // 종료·취소된 글은 바꿀 수 없다. 종료 시간이 지났으면 자동 종료 전이라도 종료로 본다 (BR-08)
        if (post.getStatus() == PostStatus.CANCELLED || post.getStatus() == PostStatus.ENDED
                || !now.isBefore(post.getEndAt())) {
            throw new BusinessException(ErrorCode.POST_NOT_EDITABLE);
        }

        Instant startAt = request.startAt().toInstant();
        Instant endAt = request.endAt().toInstant();
        Instant deadlineAt = request.deadlineAt() == null ? null : request.deadlineAt().toInstant();
        PostPolicy.validateScheduleChange(now, post.getStartAt(), startAt, endAt, deadlineAt);

        // 마감이 다시 미래가 되고 자리가 남으면 작성자가 재모집 여부를 골라야 한다. 안 보냈으면 아무것도 바꾸지 않는다
        if (post.needsReopenDecision(Post.effectiveDeadline(startAt, deadlineAt), now) && request.reopen() == null) {
            throw new BusinessException(ErrorCode.REOPEN_DECISION_REQUIRED);
        }

        boolean reopened = post.changeSchedule(startAt, endAt, deadlineAt, request.region(), request.place().strip(),
                request.reopen(), now);

        User author = users.findById(userId).orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        return new PostScheduleResponse(PostDetailResponse.of(post, author, userId, now), reopened);
    }
}
