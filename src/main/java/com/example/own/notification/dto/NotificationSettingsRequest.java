package com.example.own.notification.dto;

import jakarta.validation.constraints.NotNull;
import java.util.stream.Stream;

/**
 * PUT /v1/me/notification-settings 요청. GET과 같은 형식으로 모두 보낸다.
 * 나중에 더한 칸(alliance부터)은 아직 모르는 앱이 빼고 보낼 수 있어서, 없으면 저장된 값을 그대로 둔다.
 * 필수 알림({@link #turnsOffRequired})을 false로 보내면 REQUIRED_NOTIFICATION.
 */
public record NotificationSettingsRequest(
        @NotNull Boolean participationConfirmed,
        @NotNull Boolean scheduleChanged,
        @NotNull Boolean postCancelled,
        @NotNull Boolean participationCancelled,
        @NotNull Boolean postClosed,
        @NotNull Boolean messageRequest,
        @NotNull Boolean chatBanner,
        Boolean alliance,
        Boolean clubJoinRequest,
        Boolean clubJoinResult,
        Boolean clubKicked,
        Boolean clubRoleChanged,
        Boolean attendanceRequested,
        Boolean attendanceNoShow,
        Boolean gameReview,
        Boolean ownLevelChanged,
        Boolean moderation,
        Boolean timeoutRelease,
        Boolean postShortage,
        Boolean autoPromotionSent,
        Boolean promotedPost,
        Boolean clubPromotion,
        Boolean videoAnalysis) {

    /** 끌 수 없는 알림을 끄려고 했는지 */
    public boolean turnsOffRequired() {
        return Stream.of(participationConfirmed, scheduleChanged, clubKicked, clubRoleChanged, attendanceRequested,
                        attendanceNoShow, moderation)
                .anyMatch(Boolean.FALSE::equals);
    }
}
