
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
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import com.example.own.attendance.service.AttendanceRecords;
import com.example.own.club.service.ClubPostAccess;

@Service
public class PostScheduleService {

    private final PostRepository posts;
    private final ParticipationRepository participations;
    private final PostDetailAssembler assembler;
    private final NotificationSender notificationSender;
    private final Clock clock;
    private final PostManagers managers;
    private final ClubPostAccess clubAccess;
    private final AttendanceRecords attendanceRecords;

    PostScheduleService(
            PostRepository posts,
            ParticipationRepository participations,
            PostDetailAssembler assembler,
            NotificationSender notificationSender,
            Clock clock,
            PostManagers managers,
            ClubPostAccess clubAccess,
            AttendanceRecords attendanceRecords) {
        this.attendanceRecords = attendanceRecords;
        this.clubAccess = clubAccess;
        this.managers = managers;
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
    // 참가처럼 글보다 클럽을 먼저 잠그려면 잠그기 전에 조회가 하나 있어서 READ COMMITTED여야 한다
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PostScheduleResponse change(
            long postId,
            long userId,
            PostScheduleRequest request) {

        // 시작·종료 시각이 바뀌는 사이에 해체나 강퇴가 옛 시각을 보지 않게 클럽 행을 먼저 잠근다.
        posts.findClubId(postId).ifPresent(clubAccess::lock);

        // 상태 전이가 다른 요청과 겹치지 않게 모집글 행을 먼저 잠근다.
        Post post = posts.findByIdForUpdate(postId)
                .orElseThrow(() -> new BusinessException(ErrorCode.POST_NOT_FOUND));

        managers.require(post, userId);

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

        // 좌표를 안 보냈어도 장소가 그대로면 저장해 둔 좌표를 지키고, 장소가 바뀌면 옛 좌표는 지운다
        boolean samePlace = post.getRegion() == request.region() && post.getPlace().equals(request.place().strip());
        boolean sameTime = post.getStartAt().equals(startAt) && post.getEndAt().equals(endAt);
        if (request.latitude() != null || request.longitude() != null || !samePlace) {
            post.locate(request.latitude(), request.longitude());
        }
        // 시간이나 장소가 바뀌면 그 전에 띄운 QR 출석은 처음부터 다시 한다
        // 시작한 뒤에는 그대로 둔다. 일정을 바꿔 방장 노쇼를 지우지 못하게 한다
        if ((!samePlace || !sameTime) && !post.hasStarted(now)) {
            attendanceRecords.rescheduled(postId);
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
        // 바꾼 사람은 빼고, 클럽장이 바꿨으면 작성자에게도 보낸다.
        for (long participantId : PostRecipients.of(
                post, participations.findByPostIdAndStatusOrderByIdAsc(postId, ParticipationStatus.CONFIRMED), userId)) {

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
