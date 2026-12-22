
package com.example.own.post.service;

import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.notification.service.NotificationMessage;
import com.example.own.notification.service.NotificationSender;
import com.example.own.participation.domain.Participation;
import com.example.own.participation.domain.ParticipationStatus;
import com.example.own.participation.repository.ParticipationRepository;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostPolicy;
import com.example.own.post.dto.PostScheduleRequest;
import com.example.own.post.dto.PostScheduleResponse;
import com.example.own.post.repository.PostRepository;
import java.time.Clock;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PostScheduleService {

    private final PostRepository posts;
    private final ParticipationRepository participations;
    private final PostDetailAssembler assembler;
    private final NotificationSender notificationSender;
    private final Clock clock;

    PostScheduleService(
            PostRepository posts,
            ParticipationRepository participations,
            PostDetailAssembler assembler,
            NotificationSender notificationSender,
            Clock clock) {
        this.posts = posts;
        this.participations = participations;
        this.assembler = assembler;
        this.notificationSender = notificationSender;
        this.clock = clock;
    }

    /**
     * 일정 변경 (FR-POST-10, BR-05).
     * 모임이 종료되기 전까지, 시작한 뒤에도 바꿀 수 있다.
     * 확정 참가자 전원에게 SCHEDULE_CHANGED 알림을 보낸다 (BR-26).
     */
    @Transactional
    public PostScheduleResponse change(
            long postId,
            long userId,
            PostScheduleRequest request) {

        // 상태 전이가 다른 요청과 겹치지 않게 모집글 행을 먼저 잠근다.
        Post post = posts.findByIdForUpdate(postId)
                .orElseThrow(() -> new BusinessException(ErrorCode.POST_NOT_FOUND));

        if (!post.getAuthorId().equals(userId)) {
            throw new BusinessException(ErrorCode.NOT_POST_AUTHOR);
        }

        Instant now = clock.instant();

        if (!post.isChangeable(now)) {
            throw new BusinessException(ErrorCode.POST_NOT_EDITABLE);
        }

        // 마감 시간이 지났는데 자동 마감 전이면 먼저 마감으로 맞춘다.
        post.autoClose(now);

        Instant startAt = request.startAt().toInstant();
        Instant endAt = request.endAt().toInstant();
        Instant deadlineAt = request.deadlineAt() == null
                ? null
                : request.deadlineAt().toInstant();

        PostPolicy.validateScheduleChange(
                now,
                post.getStartAt(),
                startAt,
                endAt,
                deadlineAt);

        // 재모집 여부를 명시하지 않았다면 아무것도 변경하지 않는다.
        if (post.needsReopenDecision(
                Post.effectiveDeadline(startAt, deadlineAt), now)
                && request.reopen() == null) {
            throw new BusinessException(ErrorCode.REOPEN_DECISION_REQUIRED);
        }

        boolean reopened = post.changeSchedule(
                startAt,
                endAt,
                deadlineAt,
                request.region(),
                request.place().strip(),
                request.reopen(),
                now);

        // 확정 참가자에게 일정 변경 알림을 보낸다.
        // 필수 알림이므로 수신자가 알림 설정을 꺼도 전송 대상이다.
        for (Participation participation :
                participations.findByPostIdAndStatusOrderByIdAsc(
                        postId, ParticipationStatus.CONFIRMED)) {

            long participantId = participation.getUserId();

            // 작성자는 알림 대상에서 제외한다.
            if (participantId == post.getAuthorId()) {
                continue;
            }

            notificationSender.send(
                    NotificationMessage.scheduleChanged(
                            participantId,
                            post.getId(),
                            post.getTitle(),
                            startAt));
        }

        return new PostScheduleResponse(
                assembler.assemble(post, userId, now),
                reopened);
    }
}
