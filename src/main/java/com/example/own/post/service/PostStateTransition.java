package com.example.own.post.service;

import com.example.own.event.EventPayload;
import com.example.own.event.EventPublisher;
import com.example.own.mypage.service.ActivityRecorder;
import com.example.own.post.domain.Post;
import com.example.own.post.repository.PostRepository;
import java.time.Instant;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 모집글 한 개의 자동 마감·종료. 글마다 따로 트랜잭션을 열어서 한 글의 실패가 다른 글을 막지 않는다.
 * 모집글 행을 잠그고 상태를 다시 확인한 뒤 바꾸므로, 정기 작업이 두 번 돌거나 사용자 요청과 겹쳐도 한 번만 처리된다 (PRD 13장).
 */
@Component
public class PostStateTransition {

    /** 처리한 결과 */
    public enum Result {
        /** 바뀐 것이 없다. 후보로 읽은 뒤 다른 요청이 먼저 처리했거나 이미 처리된 글 */
        NONE,
        /** 모집 완료(마감)로 바뀜 */
        CLOSED,
        /** 종료로 바뀜 */
        ENDED
    }

    private final PostRepository posts;
    private final EventPublisher events;
    private final ActivityRecorder activityRecorder;

    PostStateTransition(PostRepository posts, EventPublisher events, ActivityRecorder activityRecorder) {
        this.activityRecorder = activityRecorder;
        this.posts = posts;
        this.events = events;
    }

    /**
     * 종료 시간이 지났으면 종료, 아니면 마감 시간이 지났을 때 모집 완료(마감)로 바꾼다.
     * 자동 마감이 누락돼 모집 중인 채로 종료 시간이 지난 글은 바로 종료로 간다 (전이표 '모집 중 + 종료 시간 도달').
     * 종료되면 커밋 뒤에 post.ended 이벤트가 나간다.
     * TODO 마감되면 작성자에게 POST_CLOSED 알림 (알림 만들기 메서드가 생기면 연결한다)
     */
    @Transactional
    public Result apply(long postId, Instant now) {
        Post post = posts.findByIdForUpdate(postId).orElse(null);
        if (post == null) {
            return Result.NONE;
        }
        if (post.autoEnd(now)) {
            activityRecorder.recordEnded(post);
            events.publish(new EventPayload.PostEnded(postId));
            return Result.ENDED;
        }
        if (post.autoClose(now)) {
            return Result.CLOSED;
        }
        return Result.NONE;
    }
}
