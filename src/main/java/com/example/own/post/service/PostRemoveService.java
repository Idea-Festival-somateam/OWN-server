
package com.example.own.post.service;

import com.example.own.attendance.service.AttendanceRecords;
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
import com.example.own.participation.repository.ParticipationRepository;
import com.example.own.post.domain.Post;
import com.example.own.post.dto.PostDetailResponse;
import com.example.own.post.repository.PostRepository;
import com.example.own.promotion.service.PromotionRecords;
import java.time.Clock;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PostRemoveService {

    private final PostRepository posts;
    private final ParticipationRepository participations;
    private final PostDetailAssembler assembler;
    private final EventPublisher events;
    private final ActivityRecorder activityRecorder;
    private final NotificationSender notificationSender;
    private final Clock clock;
    private final PostManagers managers;
    private final AttendanceRecords attendanceRecords;
    private final PromotionRecords promotionRecords;

    PostRemoveService(
            PostRepository posts,
            ParticipationRepository participations,
            PostDetailAssembler assembler,
            EventPublisher events,
            ActivityRecorder activityRecorder,
            NotificationSender notificationSender,
            Clock clock,
            PostManagers managers,
            AttendanceRecords attendanceRecords,
            PromotionRecords promotionRecords) {
        this.promotionRecords = promotionRecords;
        this.attendanceRecords = attendanceRecords;
        this.managers = managers;
        this.posts = posts;
        this.participations = participations;
        this.assembler = assembler;
        this.events = events;
        this.activityRecorder = activityRecorder;
        this.notificationSender = notificationSender;
        this.clock = clock;
    }

    /**
     * 참가자가 없을 때만 삭제한다.
     */
    @Transactional
    public void delete(long postId, long userId) {
        Post post = posts.findByIdForUpdate(postId)
                .orElseThrow(() -> new BusinessException(ErrorCode.POST_NOT_FOUND));

        managers.require(post, userId);

        if (post.hasStarted(clock.instant())) {
            throw new BusinessException(ErrorCode.POST_ALREADY_STARTED);
        }

        if (post.hasParticipants()) {
            throw new BusinessException(ErrorCode.POST_HAS_PARTICIPANTS);
        }

        posts.delete(post);
        attendanceRecords.postDeleted(postId);
        promotionRecords.postDeleted(postId);
        activityRecorder.forgetPost(postId);
        events.publish(new EventPayload.PostDeleted(postId));
    }

    /**
     * 참가자가 있을 때만 모집 취소한다.
     * 확정 참가자 전원에게 POST_CANCELLED 알림을 보낸다 (BR-26).
     */
    @Transactional
    public PostDetailResponse cancel(
            long postId,
            long userId,
            String reason) {

        Post post = posts.findByIdForUpdate(postId)
                .orElseThrow(() -> new BusinessException(ErrorCode.POST_NOT_FOUND));

        managers.require(post, userId);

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

        // 취소 전에 확정 참가자 목록을 확보한다.
        var confirmedParticipants =
                participations.findByPostIdAndStatusOrderByIdAsc(
                        postId, ParticipationStatus.CONFIRMED);

        post.cancel(now);

        // 활동 내역은 누가 취소했든 작성자의 것이다
        activityRecorder.record(
                post.getAuthorId(),
                ActivityType.POST_CANCELLED,
                postId,
                now);

        events.publish(new EventPayload.PostCancelled(postId));

        // 모집 취소 알림 → 확정 참가자
        for (long participantId : PostRecipients.of(post, confirmedParticipants, userId)) {

            notificationSender.send(
                    NotificationMessage.postCancelled(
                            participantId,
                            post.getId(),
                            post.getTitle(),
                            reason));
        }

        return assembler.assemble(post, userId, now);
    }
}
