package com.example.own.notification.dto;

import com.example.own.notification.domain.NotificationSetting;

/** GET·PUT /v1/me/notification-settings 응답 (contracts/api/05-mypage-notification.md). 필수 알림은 늘 true */
public record NotificationSettingsResponse(boolean participationConfirmed, boolean scheduleChanged,
                                           boolean postCancelled, boolean participationCancelled,
                                           boolean postClosed, boolean messageRequest, boolean chatBanner,
                                           boolean alliance, boolean clubJoinRequest, boolean clubJoinResult,
                                           boolean clubKicked, boolean clubRoleChanged,
                                           boolean attendanceRequested, boolean attendanceNoShow,
                                           boolean gameReview, boolean ownLevelChanged,
                                           boolean moderation, boolean timeoutRelease,
                                           boolean postShortage, boolean autoPromotionSent,
                                           boolean promotedPost, boolean clubPromotion,
                                           boolean videoAnalysis) {

    public static NotificationSettingsResponse from(NotificationSetting s) {
        return new NotificationSettingsResponse(true, true, s.isPostCancelled(), s.isParticipationCancelled(),
                s.isPostClosed(), s.isMessageRequest(), s.isChatBanner(), s.isAlliance(),
                s.isClubJoinRequest(), s.isClubJoinResult(), true, true, true, true, s.isGameReview(),
                s.isOwnLevelChanged(), true, s.isTimeoutRelease(), s.isPostShortage(),
                s.isAutoPromotionSent(),
                s.isPromotedPost(), s.isClubPromotion(), s.isVideoAnalysis());
    }
}
