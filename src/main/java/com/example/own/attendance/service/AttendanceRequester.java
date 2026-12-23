package com.example.own.attendance.service;

import com.example.own.attendance.domain.AttendancePolicy;
import com.example.own.attendance.domain.AttendanceSheet;
import com.example.own.attendance.repository.AttendanceSheetRepository;
import com.example.own.attendance.service.AttendanceRoles.Roles;
import com.example.own.notification.service.NotificationMessage;
import com.example.own.notification.service.NotificationSender;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostStatus;
import com.example.own.post.repository.PostRepository;
import java.time.Instant;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 모임 하나의 출석 기록 담당에게 기록해 달라고 알린다 (PRD v2 BR-108). 모집글 행을 잠그고 보낸 시간을 남겨서,
 * 작업이 겹치거나 서버를 다시 켜도 같은 알림이 두 번 가지 않는다.
 */
@Component
class AttendanceRequester {

    private final PostRepository posts;
    private final AttendanceSheetRepository sheets;
    private final GameParticipants gameParticipants;
    private final AttendanceRoles attendanceRoles;
    private final NotificationSender notifications;

    AttendanceRequester(PostRepository posts, AttendanceSheetRepository sheets, GameParticipants gameParticipants,
                        AttendanceRoles attendanceRoles, NotificationSender notifications) {
        this.posts = posts;
        this.sheets = sheets;
        this.gameParticipants = gameParticipants;
        this.attendanceRoles = attendanceRoles;
        this.notifications = notifications;
    }

    /** @return 알렸으면 true. 그 사이에 기록했거나, 이미 알렸거나, 대상이 아니면 false */
    @Transactional
    public boolean request(long postId, Instant now) {
        Post post = posts.findByIdForUpdate(postId).orElse(null);
        if (post == null || post.getClubId() == null || post.getStatus() == PostStatus.CANCELLED) {
            return false;
        }
        Instant deadline = AttendancePolicy.recordDeadline(post.getEndAt());
        if (now.isBefore(post.getEndAt()) || !now.isBefore(deadline)) {
            return false;
        }
        AttendanceSheet sheet = sheets.findByPostId(postId).orElse(null);
        Roles roles = attendanceRoles.of(post, gameParticipants.of(post), sheet);
        if (roles.leaderId() == null) {
            return false;
        }
        if (sheet == null) {
            sheet = sheets.save(new AttendanceSheet(postId));
        }
        boolean again = !now.isBefore(deadline.minus(AttendancePolicy.REMIND_BEFORE_DEADLINE));
        if (!sheet.markRequested(again, now)) {
            return false;
        }
        long receiverId = roles.deputyId() != null ? roles.deputyId() : roles.leaderId();
        notifications.send(NotificationMessage.attendanceRequested(receiverId, post.getClubId(), postId,
                post.getTitle(), deadline, roles.leaderAbsent() && roles.deputyId() == null, again));
        return true;
    }
}
