package com.example.own.post.service;

import com.example.own.event.EventPayload;
import com.example.own.event.EventPublisher;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.mypage.domain.ActivityType;
import com.example.own.mypage.service.ActivityRecorder;
import com.example.own.post.domain.Post;
import com.example.own.post.dto.PostDetailResponse;
import com.example.own.post.repository.PostRepository;
import java.time.Clock;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 모집글 삭제와 모집 취소 (FR-POST-09, BR-07). 모임 시작 전까지만 된다.
 * 참가자가 없으면 DB에서 실제로 지우고(삭제), 있으면 모집 취소 상태로 바꾼다(취소).
 * 이벤트는 커밋된 뒤에 나가서 Nest가 단체 채팅방을 지우거나 닫는다.
 * TODO 취소할 때 확정 참가자 전원에게 POST_CANCELLED 알림 (알림 만들기 메서드가 생기면 연결한다)
 */
@Service
public class PostRemoveService {

    private final PostRepository posts;
    private final PostDetailAssembler assembler;
    private final EventPublisher events;
    private final ActivityRecorder activityRecorder;
    private final Clock clock;

    PostRemoveService(PostRepository posts, PostDetailAssembler assembler, EventPublisher events,
                      ActivityRecorder activityRecorder, Clock clock) {
        this.activityRecorder = activityRecorder;
        this.posts = posts;
        this.assembler = assembler;
        this.events = events;
        this.clock = clock;
    }

    /** 참가자가 없을 때만 삭제한다. @param userId 인증 토큰에서 꺼낸 사용자 ID */
    @Transactional
    public void delete(long postId, long userId) {
        // 참가·정원 변경과 겹치지 않게 모집글 행을 먼저 잠근다 (PRD 13장)
        Post post = posts.findByIdForUpdate(postId)
                .orElseThrow(() -> new BusinessException(ErrorCode.POST_NOT_FOUND));
        requireAuthor(post, userId);
        // 시작한 모임은 삭제도 취소도 할 수 없어서 참가자 확인보다 먼저 알려 준다
        if (post.hasStarted(clock.instant())) {
            throw new BusinessException(ErrorCode.POST_ALREADY_STARTED);
        }
        if (post.hasParticipants()) {
            throw new BusinessException(ErrorCode.POST_HAS_PARTICIPANTS);
        }
        posts.delete(post);
        activityRecorder.forgetPost(postId);
        events.publish(new EventPayload.PostDeleted(postId));
    }

    /** 참가자가 있을 때만 모집 취소한다. @param reason 알림에 넣을 사유. 선택이고 저장하지 않는다 */
    @Transactional
    public PostDetailResponse cancel(long postId, long userId, String reason) {
        Post post = posts.findByIdForUpdate(postId)
                .orElseThrow(() -> new BusinessException(ErrorCode.POST_NOT_FOUND));
        requireAuthor(post, userId);
        // 이미 취소됐거나 종료된 글은 바꿀 수 없다. 종료 시간이 지났으면 자동 종료 전이라도 종료로 본다 (BR-08)
        Instant now = clock.instant();
        if (!post.isChangeable(now)) {
            throw new BusinessException(ErrorCode.POST_NOT_EDITABLE);
        }
        if (post.hasStarted(now)) {
            throw new BusinessException(ErrorCode.POST_ALREADY_STARTED);
        }
        if (!post.hasParticipants()) {
            throw new BusinessException(ErrorCode.POST_HAS_NO_PARTICIPANTS);
        }
        post.cancel(now);
        activityRecorder.record(userId, ActivityType.POST_CANCELLED, postId, now);
        events.publish(new EventPayload.PostCancelled(postId));

        return assembler.assemble(post, userId, now);
    }

    private static void requireAuthor(Post post, long userId) {
        if (!post.getAuthorId().equals(userId)) {
            throw new BusinessException(ErrorCode.NOT_POST_AUTHOR);
        }
    }
}
