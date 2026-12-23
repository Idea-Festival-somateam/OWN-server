package com.example.own.notification.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 회원의 알림 설정 (contracts/api/05-mypage-notification.md, PRD BR-26, FR-NOTI-06).
 * 끌 수 있는 종류만 저장한다. 필수 알림(참가 확정, 일정 변경)은 늘 켜져 있어서 칸이 없다.
 * 행이 없는 회원은 모두 켜져 있다고 본다.
 */
@Entity
@Table(name = "notification_settings")
public class NotificationSetting {

    /** 회원 ID. 회원마다 한 줄이다 */
    @Id
    @Column(name = "user_id")
    private Long userId;

    @Column(name = "post_cancelled", nullable = false)
    private boolean postCancelled;

    @Column(name = "participation_cancelled", nullable = false)
    private boolean participationCancelled;

    @Column(name = "post_closed", nullable = false)
    private boolean postClosed;

    @Column(name = "message_request", nullable = false)
    private boolean messageRequest;

    /** 앱이 쓰는 설정. 서버는 저장만 한다 */
    @Column(name = "chat_banner", nullable = false)
    private boolean chatBanner;

    /** 연합 요청·수락·해제 (PRD v2 BR-108) */
    @Column(nullable = false)
    private boolean alliance;

    protected NotificationSetting() {
    }

    /** 모두 켠 기본 설정 */
    public static NotificationSetting defaults(long userId) {
        NotificationSetting setting = new NotificationSetting();
        setting.userId = userId;
        setting.change(true, true, true, true, true, true);
        return setting;
    }

    public void change(boolean postCancelled, boolean participationCancelled, boolean postClosed,
                       boolean messageRequest, boolean chatBanner, boolean alliance) {
        this.postCancelled = postCancelled;
        this.participationCancelled = participationCancelled;
        this.postClosed = postClosed;
        this.messageRequest = messageRequest;
        this.chatBanner = chatBanner;
        this.alliance = alliance;
    }

    /** 이 종류의 알림을 만들어도 되는지. 필수 알림은 늘 true */
    public boolean allows(NotificationType type) {
        if (type.isRequired()) {
            return true;
        }
        return switch (type) {
            case PARTICIPATION_CONFIRMED, SCHEDULE_CHANGED -> true;
            case POST_CANCELLED -> postCancelled;
            case PARTICIPATION_CANCELLED -> participationCancelled;
            case POST_CLOSED -> postClosed;
            case MESSAGE_REQUEST_RECEIVED, MESSAGE_REQUEST_ACCEPTED -> messageRequest;
            case ALLIANCE_REQUESTED, ALLIANCE_ACCEPTED, ALLIANCE_ENDED -> alliance;
        };
    }

    public Long getUserId() {
        return userId;
    }

    public boolean isPostCancelled() {
        return postCancelled;
    }

    public boolean isParticipationCancelled() {
        return participationCancelled;
    }

    public boolean isPostClosed() {
        return postClosed;
    }

    public boolean isMessageRequest() {
        return messageRequest;
    }

    public boolean isChatBanner() {
        return chatBanner;
    }

    public boolean isAlliance() {
        return alliance;
    }
}
