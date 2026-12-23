package com.example.own.notification.domain;

import com.example.own.notification.dto.NotificationSettingsRequest;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 회원의 알림 설정 (contracts/api/05-mypage-notification.md, PRD BR-26, FR-NOTI-06).
 * 끌 수 있는 종류만 저장한다. 필수 알림({@link NotificationType#isRequired})은 늘 켜져 있어서 칸이 없다.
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

    /** 가입 신청이 옴 (클럽장과 운영진이 받는다) */
    @Column(name = "club_join_request", nullable = false)
    private boolean clubJoinRequest;

    /** 내 가입 신청의 승인·거절 */
    @Column(name = "club_join_result", nullable = false)
    private boolean clubJoinResult;

    /** 활약 평가 열림과 MVP */
    @Column(name = "game_review", nullable = false)
    private boolean gameReview;

    @Column(name = "own_level_changed", nullable = false)
    private boolean ownLevelChanged;

    /** 타임아웃 해제 요청(클럽장)과 결과(요청한 사람) */
    @Column(name = "timeout_release", nullable = false)
    private boolean timeoutRelease;

    /** 마감 24시간 전 인원 부족 */
    @Column(name = "post_shortage", nullable = false)
    private boolean postShortage;

    /** 자동 홍보 보냄 (작성자가 받는다) */
    @Column(name = "auto_promotion_sent", nullable = false)
    private boolean autoPromotionSent;

    /** 추천 모임. 끄면 홍보 대상에서 빠진다 (PRD v2 BR-91) */
    @Column(name = "promoted_post", nullable = false)
    private boolean promotedPost;

    /** 클럽 홍보 (클럽장과 운영진이 받는다) */
    @Column(name = "club_promotion", nullable = false)
    private boolean clubPromotion;

    /** 영상 분석이 끝나거나 실패함 */
    @Column(name = "video_analysis", nullable = false)
    private boolean videoAnalysis;

    protected NotificationSetting() {
    }

    /** 모두 켠 기본 설정 */
    public static NotificationSetting defaults(long userId) {
        NotificationSetting setting = new NotificationSetting();
        setting.userId = userId;
        setting.postCancelled = true;
        setting.participationCancelled = true;
        setting.postClosed = true;
        setting.messageRequest = true;
        setting.chatBanner = true;
        setting.alliance = true;
        setting.clubJoinRequest = true;
        setting.clubJoinResult = true;
        setting.gameReview = true;
        setting.ownLevelChanged = true;
        setting.timeoutRelease = true;
        setting.postShortage = true;
        setting.autoPromotionSent = true;
        setting.promotedPost = true;
        setting.clubPromotion = true;
        setting.videoAnalysis = true;
        return setting;
    }

    /** 요청에 없는(null) 칸은 저장된 값을 그대로 둔다. 필수 알림 칸은 보지 않는다. */
    public void change(NotificationSettingsRequest request) {
        this.postCancelled = request.postCancelled();
        this.participationCancelled = request.participationCancelled();
        this.postClosed = request.postClosed();
        this.messageRequest = request.messageRequest();
        this.chatBanner = request.chatBanner();
        this.alliance = orKeep(request.alliance(), alliance);
        this.clubJoinRequest = orKeep(request.clubJoinRequest(), clubJoinRequest);
        this.clubJoinResult = orKeep(request.clubJoinResult(), clubJoinResult);
        this.gameReview = orKeep(request.gameReview(), gameReview);
        this.ownLevelChanged = orKeep(request.ownLevelChanged(), ownLevelChanged);
        this.timeoutRelease = orKeep(request.timeoutRelease(), timeoutRelease);
        this.postShortage = orKeep(request.postShortage(), postShortage);
        this.autoPromotionSent = orKeep(request.autoPromotionSent(), autoPromotionSent);
        this.promotedPost = orKeep(request.promotedPost(), promotedPost);
        this.clubPromotion = orKeep(request.clubPromotion(), clubPromotion);
        this.videoAnalysis = orKeep(request.videoAnalysis(), videoAnalysis);
    }

    private static boolean orKeep(Boolean requested, boolean saved) {
        return requested == null ? saved : requested;
    }

    /** 이 종류의 알림을 만들어도 되는지. 필수 알림은 늘 true */
    public boolean allows(NotificationType type) {
        return switch (type) {
            case PARTICIPATION_CONFIRMED, SCHEDULE_CHANGED, CLUB_KICKED, CLUB_ROLE_CHANGED, ATTENDANCE_REQUESTED,
                 ATTENDANCE_NO_SHOW, MODERATION_WARNED, USER_TIMED_OUT -> true;
            case POST_CANCELLED -> postCancelled;
            case PARTICIPATION_CANCELLED -> participationCancelled;
            case POST_CLOSED -> postClosed;
            case MESSAGE_REQUEST_RECEIVED, MESSAGE_REQUEST_ACCEPTED -> messageRequest;
            case ALLIANCE_REQUESTED, ALLIANCE_ACCEPTED, ALLIANCE_ENDED -> alliance;
            case CLUB_JOIN_REQUESTED -> clubJoinRequest;
            case CLUB_JOIN_APPROVED, CLUB_JOIN_REJECTED -> clubJoinResult;
            case REVIEW_OPENED, MVP_SELECTED -> gameReview;
            case OWN_LEVEL_CHANGED -> ownLevelChanged;
            case TIMEOUT_RELEASE_REQUESTED, TIMEOUT_RELEASE_DECIDED -> timeoutRelease;
            case POST_SHORTAGE -> postShortage;
            case PROMOTION_SENT -> autoPromotionSent;
            case PROMOTED_POST -> promotedPost;
            case CLUB_PROMOTED -> clubPromotion;
            case VIDEO_ANALYSIS_FINISHED -> videoAnalysis;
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

    public boolean isClubJoinRequest() {
        return clubJoinRequest;
    }

    public boolean isClubJoinResult() {
        return clubJoinResult;
    }

    public boolean isGameReview() {
        return gameReview;
    }

    public boolean isOwnLevelChanged() {
        return ownLevelChanged;
    }

    public boolean isAutoPromotionSent() {
        return autoPromotionSent;
    }

    public boolean isPromotedPost() {
        return promotedPost;
    }

    public boolean isClubPromotion() {
        return clubPromotion;
    }

    public boolean isVideoAnalysis() {
        return videoAnalysis;
    }

    public boolean isTimeoutRelease() {
        return timeoutRelease;
    }

    public boolean isPostShortage() {
        return postShortage;
    }
}
