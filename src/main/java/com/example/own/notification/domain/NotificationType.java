package com.example.own.notification.domain;

/**
 * 앱 내 알림 종류와 받는 사람 (contracts/api/05-mypage-notification.md, PRD BR-26).
 * 채팅 메시지는 알림 목록에 쌓지 않는다 (FR-NOTI-03).
 */
public enum NotificationType {
    /** 새 참가자가 확정됨 → 작성자. 필수 알림 */
    PARTICIPATION_CONFIRMED,
    /** 참가자가 취소함 → 작성자 */
    PARTICIPATION_CANCELLED,
    /** 정원이 다 차거나 마감 시간이 돼서 모집 완료 → 작성자 */
    POST_CLOSED,
    /** 일정 변경 → 확정 참가자. 필수 알림 */
    SCHEDULE_CHANGED,
    /** 모집 취소 → 확정 참가자 */
    POST_CANCELLED,
    /** 메시지 요청을 받음 → 받은 사람 (Nest가 내부 API로 만든다) */
    MESSAGE_REQUEST_RECEIVED,
    /** 보낸 메시지 요청이 수락됨 → 보낸 사람 (Nest가 내부 API로 만든다) */
    MESSAGE_REQUEST_ACCEPTED,
    /** 연합 요청이 옴 → 상대 클럽장 (PRD v2 BR-108) */
    ALLIANCE_REQUESTED,
    /** 보낸 연합 요청이 수락됨 → 요청한 클럽의 클럽장 */
    ALLIANCE_ACCEPTED,
    /** 연합이 풀리거나 상대 클럽이 해체됨 → 상대 클럽장 */
    ALLIANCE_ENDED,
    /** '승인 후 가입' 클럽에 가입 신청이 옴 → 클럽장과 운영진 (PRD v2 BR-108) */
    CLUB_JOIN_REQUESTED,
    /** 가입 신청이 승인됨 → 신청한 사람 */
    CLUB_JOIN_APPROVED,
    /** 가입 신청이 거절됨 → 신청한 사람 */
    CLUB_JOIN_REJECTED,
    /** 클럽에서 강퇴됨 → 강퇴된 사람. 필수 알림 */
    CLUB_KICKED,
    /** 클럽장을 넘겨받거나 운영진·대리인으로 지정·해제됨 → 본인. 필수 알림 */
    CLUB_ROLE_CHANGED,
    /** 모임이 끝나서 출석을 기록할 때가 됨 → 대리인, 없으면 클럽장. 필수 알림 */
    ATTENDANCE_REQUESTED,
    /** 노쇼로 기록됨 → 본인. 필수 알림 */
    ATTENDANCE_NO_SHOW,
    /** 활약 평가가 열림 → 출석한 참가자 */
    REVIEW_OPENED,
    /** 평가가 끝나고 MVP로 뽑힘 → 본인 */
    MVP_SELECTED,
    /** OWN 등급이 오르거나 내림 → 본인 */
    OWN_LEVEL_CHANGED,
    /** 댓글이나 단체 채팅이 걸려 경고 → 본인. 필수 알림 */
    MODERATION_WARNED,
    /** 댓글이나 단체 채팅이 걸려 타임아웃 → 본인. 필수 알림 */
    USER_TIMED_OUT,
    /** 타임아웃 해제 요청이 옴 → 클럽장 */
    TIMEOUT_RELEASE_REQUESTED,
    /** 클럽장이 해제 요청에 '풀기'나 '그대로'를 고름 → 요청한 사람 */
    TIMEOUT_RELEASE_DECIDED,
    /** 마감 24시간 전에 확정 인원이 정원의 절반보다 적음 → 작성자 */
    POST_SHORTAGE,
    /** 추천 모임 → 홍보 대상 개인 */
    PROMOTED_POST,
    /** 클럽 홍보 → 대상 클럽의 클럽장과 운영진 */
    CLUB_PROMOTED,
    /** 자동 홍보를 보냄 → 작성자 */
    PROMOTION_SENT,
    /** 영상 분석이 끝나거나 실패함 → 본인 */
    VIDEO_ANALYSIS_FINISHED;

    /** 끌 수 없는 필수 알림인지 (PRD BR-26, PRD v2 BR-108) */
    public boolean isRequired() {
        return switch (this) {
            case PARTICIPATION_CONFIRMED, SCHEDULE_CHANGED, CLUB_KICKED, CLUB_ROLE_CHANGED, ATTENDANCE_REQUESTED,
                 ATTENDANCE_NO_SHOW, MODERATION_WARNED, USER_TIMED_OUT -> true;
            default -> false;
        };
    }

    /** 모집글, 메시지 요청, 클럽, 영상 분석 어디에도 연결하지 않는 알림인지. 앱은 내 화면으로 간다 */
    public boolean hasNoTarget() {
        return this == OWN_LEVEL_CHANGED || this == MODERATION_WARNED || this == USER_TIMED_OUT;
    }
}
