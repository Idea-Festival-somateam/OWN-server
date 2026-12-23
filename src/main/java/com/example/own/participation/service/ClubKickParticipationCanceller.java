package com.example.own.participation.service;

import com.example.own.event.EventPayload;
import com.example.own.event.EventPublisher;
import com.example.own.mypage.domain.ActivityType;
import com.example.own.mypage.service.ActivityRecorder;
import com.example.own.notification.service.NotificationMessage;
import com.example.own.notification.service.NotificationSender;
import com.example.own.participation.domain.Participation;
import com.example.own.participation.domain.ParticipationStatus;
import com.example.own.participation.repository.ParticipationRepository;
import com.example.own.post.domain.ClosedReason;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostStatus;
import com.example.own.post.repository.PostRepository;
import com.example.own.user.domain.User;
import com.example.own.user.repository.UserRepository;
import java.time.Instant;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 강퇴된 사람의 시작 전 클럽 모집글 확정 참가를 취소한다 (PRD v2 BR-46).
 * 마감 전이면 빈자리를 다시 모집하고, 마감 뒤면 다시 모집하지 않는다 (PRD BR-12, BR-15).
 */
@Component
public class ClubKickParticipationCanceller {

    private final PostRepository posts;
    private final ParticipationRepository participations;
    private final UserRepository users;
    private final EventPublisher events;
    private final ActivityRecorder activityRecorder;
    private final NotificationSender notificationSender;

    ClubKickParticipationCanceller(PostRepository posts, ParticipationRepository participations, UserRepository users,
                                   EventPublisher events, ActivityRecorder activityRecorder,
                                   NotificationSender notificationSender) {
        this.posts = posts;
        this.participations = participations;
        this.users = users;
        this.events = events;
        this.activityRecorder = activityRecorder;
        this.notificationSender = notificationSender;
    }

    /**
     * 강퇴 트랜잭션 안에서, 클럽 행을 잠근 뒤에 부른다. 그 트랜잭션은 READ COMMITTED여야 한다.
     * 글을 잠그는 사이에 본인이 취소했을 수 있어서, 잠근 뒤에 참가를 다시 읽는다.
     *
     * @return 취소한 참가의 수
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public int cancel(long clubId, long userId, Instant now) {
        int cancelled = 0;
        for (long postId : posts.findIdsToCancelOnKick(clubId, userId, now)) {
            Post post = posts.findByIdForUpdate(postId).orElse(null);
            if (post == null || post.getStatus() == PostStatus.CANCELLED || post.hasStarted(now)) {
                continue;
            }
            Participation participation = participations
                    .findByPostIdAndUserIdAndStatus(postId, userId, ParticipationStatus.CONFIRMED)
                    .orElse(null);
            if (participation == null) {
                continue;
            }
            // 마감 시간이 지났는데 자동 마감 전이면 먼저 마감으로 맞춘다
            if (post.autoClose(now)) {
                // 여기서 마감시키면 자동 마감 작업은 이 글을 지나치므로 마감 알림을 지금 보낸다
                notificationSender.send(NotificationMessage.postClosed(
                        post.getAuthorId(), postId, post.getTitle(), ClosedReason.DEADLINE));
            }
            participation.cancel(now);
            post.cancelParticipant(now);
            cancelled++;

            activityRecorder.record(userId, ActivityType.PARTICIPATION_CANCELLED, postId, now);
            events.publish(new EventPayload.ParticipationCancelled(postId, userId, EventPayload.CancelReason.KICKED));
            String nickname = users.findById(userId).map(User::getNickname).orElse("");
            notificationSender.send(NotificationMessage.participationCancelled(
                    post.getAuthorId(), postId, post.getTitle(), nickname));
        }
        return cancelled;
    }
}
