package com.example.own.notification.dto;

import com.example.own.global.config.ClockConfig;
import com.example.own.notification.domain.Notification;
import com.example.own.notification.domain.NotificationType;
import java.time.OffsetDateTime;

/**
 * GET /v1/notifications 항목 (contracts/api/05-mypage-notification.md).
 * 모집글 알림은 postId가 있고 requestId가 null, 메시지 요청 알림은 그 반대다. 연합 알림은 clubId(받는 사람의 클럽)만 있다.
 */
public record NotificationResponse(long notificationId, NotificationType type, String title, String body,
                                   Long postId, Long requestId, Long clubId, Long analysisId, boolean aiGenerated,
                                   boolean read, OffsetDateTime createdAt) {

    public static NotificationResponse from(Notification n) {
        return new NotificationResponse(n.getId(), n.getType(), n.getTitle(), n.getBody(), n.getPostId(),
                n.getRequestId(), n.getClubId(), n.getAnalysisId(), n.isAiGenerated(), n.isRead(),
                ClockConfig.toSeoul(n.getCreatedAt()));
    }
}
