package com.example.own.attendance.service;

import com.example.own.attendance.domain.AttendancePolicy;
import com.example.own.attendance.domain.AttendanceSheet;
import com.example.own.notification.service.NotificationMessage;
import com.example.own.notification.service.NotificationSender;
import com.example.own.post.domain.Post;
import java.time.Instant;
import java.util.Collection;
import org.springframework.stereotype.Component;

/** 출석 기록이 바뀔 때 보내는 알림 (PRD v2 BR-108). 출석을 바꾸는 트랜잭션 안에서 부른다. */
@Component
class AttendanceNotifier {

    private final NotificationSender notifications;

    AttendanceNotifier(NotificationSender notifications) {
        this.notifications = notifications;
    }

    /** 출석을 처음 저장해서 평가가 열렸다. 자동 처리가 많이 늦어 평가 기한도 지났으면 보내지 않는다. */
    void reviewOpened(Post post, AttendanceSheet sheet, Collection<Long> attendedIds, Instant now) {
        Instant deadline = sheet.getRecordedAt().plus(AttendancePolicy.REVIEW_PERIOD);
        // 활약 평가는 클럽 모임에만 있다
        if (post.getClubId() != null && now.isBefore(deadline)) {
            attendedIds.forEach(userId -> notifications.send(NotificationMessage.reviewOpened(
                    userId, post.getClubId(), post.getId(), post.getTitle(), deadline)));
        }
    }

    void noShow(Post post, Collection<Long> userIds) {
        userIds.forEach(userId -> notifications.send(NotificationMessage.noShow(userId, post.getClubId(), post.getId(),
                post.getTitle(), AttendancePolicy.recordDeadline(post.getEndAt()))));
    }

    void hostAbsent(Post post) {
        notifications.send(NotificationMessage.hostAbsent(post.getAuthorId(), post.getClubId(), post.getId(),
                post.getTitle()));
    }

    void deputyChanged(Post post, long userId, boolean assigned) {
        notifications.send(NotificationMessage.deputyChanged(userId, post.getClubId(), post.getId(), post.getTitle(),
                assigned));
    }
}
