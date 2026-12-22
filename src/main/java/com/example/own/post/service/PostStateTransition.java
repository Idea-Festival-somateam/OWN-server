package com.example.own.post.service;

import com.example.own.event.EventPayload;
import com.example.own.event.EventPublisher;
import com.example.own.mypage.service.ActivityRecorder;
import com.example.own.notification.service.NotificationMessage;
import com.example.own.notification.service.NotificationSender;
import com.example.own.post.domain.ClosedReason;
import com.example.own.post.domain.Post;
import com.example.own.post.repository.PostRepository;
import java.time.Instant;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 모집글 한 개의 자동 마감·종료.
 * 글마다 따로 트랜잭션을 열어서 한 글의 실패가 다른 글을 막지 않는다.
 * 모집글 행을 잠그고 상태를 다시 확인한 뒤 바꾸므로,
 * 정기 작업이 두 번 돌거나 사용자 요청과 겹쳐도 한 번만 처리된다 (PRD 13장).
 */
@Component
public class PostStateTransition {

    /** 처리한 결과 */
    public enum Result {
        /** 바뀐 것이 없다. */
        NONE,
        /** 모집 완료(마감)로 바뀜 */
        CLOSED,
        /** 종료로 바뀜 */
        ENDED
    }

    private final PostRepository posts;
    private final EventPublisher events;
    private final ActivityRecorder activityRecorder;
    private final NotificationSender notificationSender;

    PostStateTransition(
            PostRepository posts,
            EventPublisher events,
            ActivityRecorder activityRecorder,
            NotificationSender notificationSender) {
        this.posts = posts;
        this.events = events;
        this.activityRecorder = activityRecorder;
        this.notificationSender = notificationSender;
    }

    /**
     * 종료 시간이 지났으면 종료,
     * 아니면 마감 시간이 지났을 때 모집 완료(마감)로 바꾼다.
     * 자동 마감이 누락되어 모집 중인 채로 종료 시간이 지난 글은 바로 종료로 간다.
     * 마감되면 작성자에게 POST_CLOSED 알림을 보낸다.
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
            notificationSender.send(
                    NotificationMessage.postClosed(
                            post.getAuthorId(),
                            post.getId(),
                            post.getTitle(),
                            ClosedReason.DEADLINE
                    )
            );
            return Result.CLOSED;
        }

        return Result.NONE;
    }
}
