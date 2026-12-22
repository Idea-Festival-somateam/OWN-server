
package com.example.own.participation.service;

import com.example.own.event.EventPayload;
import com.example.own.event.EventPublisher;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.mypage.domain.ActivityType;
import com.example.own.mypage.service.ActivityRecorder;
import com.example.own.notification.service.NotificationMessage;
import com.example.own.notification.service.NotificationSender;
import com.example.own.participation.domain.Participation;
import com.example.own.participation.domain.ParticipationStatus;
import com.example.own.participation.dto.ParticipationCancelResponse;
import com.example.own.participation.dto.ParticipationResponse;
import com.example.own.participation.repository.ParticipationRepository;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostState;
import com.example.own.post.repository.PostRepository;
import com.example.own.user.domain.User;
import com.example.own.user.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 참가 취소 (FR-JOIN-03, BR-11, BR-12).
 * 마감 시간 전까지만 취소할 수 있고,
 * 정원 때문에 닫힌 글이면 다시 모집 중이 된다.
 *
 * 작성자에게 PARTICIPATION_CANCELLED 알림을 보낸다 (BR-26).
 */
@Service
public class ParticipationCancelService {

    private final PostRepository posts;
    private final ParticipationRepository participations;
    private final UserRepository users;
    private final EventPublisher events;
    private final ActivityRecorder activityRecorder;
    private final NotificationSender notificationSender;
    private final Clock clock;

    ParticipationCancelService(
            PostRepository posts,
            ParticipationRepository participations,
            UserRepository users,
            EventPublisher events,
            ActivityRecorder activityRecorder,
            NotificationSender notificationSender,
            Clock clock) {
        this.posts = posts;
        this.participations = participations;
        this.users = users;
        this.events = events;
        this.activityRecorder = activityRecorder;
        this.notificationSender = notificationSender;
        this.clock = clock;
    }

    /**
     * @param userId 인증 토큰에서 꺼낸 사용자 ID. 내 참가만 취소할 수 있다.
     */
    @Transactional
    public ParticipationCancelResponse cancel(long postId, long userId) {
        Post post = posts.findByIdForUpdate(postId)
                .orElseThrow(() -> new BusinessException(ErrorCode.POST_NOT_FOUND));

        Instant now = clock.instant();

        Optional<Participation> confirmed =
                participations.findByPostIdAndUserIdAndStatus(
                        postId, userId, ParticipationStatus.CONFIRMED);

        if (confirmed.isEmpty()) {
            // 이미 취소한 사람이 다시 요청하면 에러가 아니라 200과 현재 상태를 준다.
            // 재취소에서는 활동 내역과 알림을 중복 기록하지 않는다.
            if (participations.existsByPostIdAndUserIdAndStatus(
                    postId, userId, ParticipationStatus.CANCELLED)) {
                return response(ParticipationStatus.CANCELLED, post, now);
            }

            throw new BusinessException(ErrorCode.NOT_PARTICIPATING);
        }

        // 마감 시간 전까지만 취소할 수 있다.
        // 자동 마감 전이라도 서버 시간으로 판단한다 (BR-11, FR-STATE-03).
        if (!now.isBefore(post.getDeadlineAt())) {
            throw new BusinessException(ErrorCode.CANCEL_DEADLINE_PASSED);
        }

        User user = users.findById(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));

        confirmed.get().cancel(now);

        // 확정 인원을 줄이고, 정원 때문에 닫힌 글이면 다시 모집 중으로 돌린다.
        // (PRD 6장, BR-12)
        post.cancelParticipant(now);

        participations.flush();

        // 마이페이지 활동 내역 기록 (FR-MY-03)
        activityRecorder.record(
                userId, ActivityType.PARTICIPATION_CANCELLED, postId, now);

        events.publish(new EventPayload.ParticipationCancelled(
                postId,
                userId,
                EventPayload.CancelReason.USER_CANCELLED));

        // 참가 취소 알림 → 모집글 작성자
        // NotificationSender가 본 작업의 커밋 이후 알림을 생성한다.
        notificationSender.send(
                NotificationMessage.participationCancelled(
                        post.getAuthorId(),
                        post.getId(),
                        post.getTitle(),
                        user.getNickname()
                )
        );

        return response(ParticipationStatus.CANCELLED, post, now);
    }

    private static ParticipationCancelResponse response(
            ParticipationStatus status, Post post, Instant now) {

        PostState state = post.effectiveState(now);

        return new ParticipationCancelResponse(
                status,
                new ParticipationResponse.PostInfo(
                        post.getId(),
                        state.status(),
                        state.closedReason(),
                        post.getConfirmedCount(),
                        post.getCapacity()));
    }
}
