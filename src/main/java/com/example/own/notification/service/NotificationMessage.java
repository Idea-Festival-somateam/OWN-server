package com.example.own.notification.service;

import com.example.own.global.config.ClockConfig;
import com.example.own.club.domain.ClubRole;
import com.example.own.moderation.domain.FlaggedSource;
import com.example.own.moderation.domain.ModerationCategory;
import com.example.own.notification.domain.Notification;
import com.example.own.notification.domain.NotificationType;
import com.example.own.post.domain.ClosedReason;
import com.example.own.user.domain.Level;
import com.example.own.user.domain.Sport;
import com.example.own.video.domain.VideoFailureReason;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.TextStyle;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 만들 알림 하나: 받는 사람, 종류, 문구, 연결할 모집글이나 메시지 요청이나 클럽. 경기 기록 알림은 모집글과 클럽을 같이 담는다.
 * 다른 도메인은 종류별 정적 메서드로 만들어서 {@link NotificationSender}에 넘긴다. 문구는 여기서만 정한다.
 *
 * <p>문구는 계약의 SCHEDULE_CHANGED 예시("일정이 바뀌었어요" / "주말 배드민턴 초보 모임이 12/14(일) 14:00로 바뀌었어요.")에
 * 맞췄고, 나머지 종류의 문구는 제안이다. 팀이 정하면 여기만 바꾼다.
 */
public record NotificationMessage(long userId, NotificationType type, String title, String body, Long postId,
                                  Long requestId, Long clubId, boolean aiGenerated, Long analysisId) {

    public NotificationMessage(long userId, NotificationType type, String title, String body, Long postId,
                               Long requestId, Long clubId, boolean aiGenerated) {
        this(userId, type, title, body, postId, requestId, clubId, aiGenerated, null);
    }

    public NotificationMessage(long userId, NotificationType type, String title, String body, Long postId,
                               Long requestId, Long clubId) {
        this(userId, type, title, body, postId, requestId, clubId, false);
    }

    /** 모집글이나 메시지 요청에 연결된 알림 */
    public NotificationMessage(long userId, NotificationType type, String title, String body, Long postId,
                               Long requestId) {
        this(userId, type, title, body, postId, requestId, null);
    }

    public NotificationMessage {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(title, "title");
        Objects.requireNonNull(body, "body");
        boolean noTarget = postId == null && requestId == null && clubId == null;
        boolean video = type == NotificationType.VIDEO_ANALYSIS_FINISHED;
        if (video != (analysisId != null)) {
            throw new IllegalArgumentException("analysisId가 종류에 맞지 않는다: " + type);
        }
        if (noTarget != (type.hasNoTarget() || video) || (requestId != null && (postId != null || clubId != null))) {
            throw new IllegalArgumentException("postId, requestId, clubId가 종류에 맞지 않는다: " + type);
        }
        title = cut(title, Notification.TITLE_MAX);
        body = cut(body, Notification.BODY_MAX);
    }

    Notification toNotification(Instant createdAt) {
        return new Notification(userId, type, title, body, postId, requestId, clubId, aiGenerated, analysisId,
                createdAt);
    }

    /** 추천 모임 → 홍보 대상 개인 (PRD v2 BR-90, BR-108). 본문이 홍보 문구다. */
    public static NotificationMessage promotedPost(long userId, long postId, String message, boolean aiGenerated) {
        return new NotificationMessage(userId, NotificationType.PROMOTED_POST, "추천 모임이 있어요", message, postId,
                null, null, aiGenerated);
    }

    /**
     * 클럽 홍보 → 대상 클럽의 클럽장과 운영진 (PRD v2 BR-90, BR-108). 본문이 홍보 문구다.
     *
     * @param clubId 홍보를 받은 클럽
     */
    public static NotificationMessage clubPromoted(long userId, long postId, long clubId, String message,
                                                   boolean aiGenerated) {
        return new NotificationMessage(userId, NotificationType.CLUB_PROMOTED, "우리 클럽에 홍보가 왔어요", message,
                postId, null, clubId, aiGenerated);
    }

    /** 자동 홍보를 보냄 → 작성자 (PRD v2 BR-93, BR-108). 본문에 보낸 문구와 받은 수가 있다. */
    public static NotificationMessage promotionSent(long userId, long postId, String message, int userCount,
                                                    int clubCount, boolean aiGenerated) {
        return new NotificationMessage(userId, NotificationType.PROMOTION_SENT, "자동 홍보를 보냈어요",
                message + "\n(개인 " + userCount + "명, 클럽 " + clubCount + "곳에 보냈어요)", postId, null, null,
                aiGenerated);
    }

    /** 영상 분석이 끝남 → 본인 (PRD v2 BR-108). 등급은 적지 않는다. 앱이 주의 문구와 함께 결과 화면에서 보여 준다 (BR-99) */
    public static NotificationMessage videoAnalyzed(long userId, long analysisId, Sport sport, String motionName) {
        return video(userId, analysisId, "영상 분석이 끝났어요",
                sport.displayName() + " " + motionName + " 분석이 끝났어요. 결과를 확인해 보세요.");
    }

    /** 영상을 분석하지 못함 → 본인 (PRD v2 BR-100, BR-108). 문구는 contracts/api/13-video-grade.md의 안내 문구다 */
    public static NotificationMessage videoAnalysisFailed(long userId, long analysisId, VideoFailureReason reason) {
        return video(userId, analysisId, "영상을 분석하지 못했어요", switch (reason) {
            case NO_PERSON -> "사람이 잘 보이지 않아요. 머리부터 발끝까지 나오게 다시 찍어 주세요.";
            case NOT_EXERCISE -> "운동하는 모습을 찾지 못했어요. 동작이 보이게 다시 찍어 주세요.";
            case TOO_DARK -> "너무 어두워요. 밝은 곳에서 다시 찍어 주세요.";
            case AI_ERROR -> "지금은 분석할 수 없어요. 잠시 후 다시 시도해 주세요.";
        });
    }

    private static NotificationMessage video(long userId, long analysisId, String title, String body) {
        return new NotificationMessage(userId, NotificationType.VIDEO_ANALYSIS_FINISHED, title, body, null, null, null,
                false, analysisId);
    }

    /** 새 참가자가 확정됨 → 작성자 (BR-26). */
    public static NotificationMessage participationConfirmed(long authorId, long postId, String postTitle,
                                                             String participantNickname) {
        return post(authorId, NotificationType.PARTICIPATION_CONFIRMED, "새 참가자가 들어왔어요",
                participantNickname + "님이 " + postTitle + "에 참가했어요.", postId);
    }

    /** 참가자가 취소함 → 작성자 (BR-26). */
    public static NotificationMessage participationCancelled(long authorId, long postId, String postTitle,
                                                             String participantNickname) {
        return post(authorId, NotificationType.PARTICIPATION_CANCELLED, "참가가 취소됐어요",
                participantNickname + "님이 " + postTitle + " 참가를 취소했어요.", postId);
    }

    /** 정원이 다 차거나(CAPACITY) 마감 시간이 돼서(DEADLINE) 모집 완료 → 작성자 (BR-26). */
    public static NotificationMessage postClosed(long authorId, long postId, String postTitle, ClosedReason reason) {
        String body = reason == ClosedReason.CAPACITY
                ? postTitle + " 정원이 다 차서 모집이 끝났어요."
                : postTitle + " 마감 시간이 돼서 모집이 끝났어요.";
        return post(authorId, NotificationType.POST_CLOSED, "모집이 마감됐어요", body, postId);
    }

    /** 일정 변경 → 확정 참가자 (BR-26). 바뀐 시작 시간을 서울 시간으로 적는다 (FR-NOTI-02). */
    public static NotificationMessage scheduleChanged(long participantId, long postId, String postTitle,
                                                      Instant newStartAt) {
        return post(participantId, NotificationType.SCHEDULE_CHANGED, "일정이 바뀌었어요",
                postTitle + subjectParticle(postTitle) + " " + shortDateTime(newStartAt) + directionParticle(newStartAt)
                        + " 바뀌었어요.", postId);
    }

    /** 마감 24시간 전에 확정 인원이 정원의 절반보다 적음 → 작성자 (PRD v2 BR-86, BR-108). 인원에는 작성자도 들어 있다. */
    public static NotificationMessage postShortage(long authorId, long postId, String postTitle, Instant deadline,
                                                   int confirmedCount, int capacity) {
        return post(authorId, NotificationType.POST_SHORTAGE, "아직 인원이 부족해요",
                postTitle + " 모집이 " + shortDateTime(deadline) + "에 끝나는데 지금 " + capacity + "명 중 "
                        + confirmedCount + "명이 모였어요.", postId);
    }

    /** 모집 취소 → 확정 참가자 (BR-26). 작성자가 적은 취소 사유가 있으면 붙인다 (FR-NOTI-02, 03-posts.md). */
    public static NotificationMessage postCancelled(long participantId, long postId, String postTitle,
                                                    String reason) {
        String body = postTitle + " 모집이 취소됐어요.";
        if (reason != null && !reason.isBlank()) {
            body += " 사유: " + reason.strip();
        }
        return post(participantId, NotificationType.POST_CANCELLED, "모집이 취소됐어요", body, postId);
    }

    /** 메시지 요청을 받음 → 받은 사람 (BR-26, FR-NOTI-08). */
    public static NotificationMessage messageRequestReceived(long receiverId, long requestId, String senderNickname) {
        return request(receiverId, NotificationType.MESSAGE_REQUEST_RECEIVED, "메시지 요청이 왔어요",
                senderNickname + "님이 메시지 요청을 보냈어요.", requestId);
    }

    /** 보낸 메시지 요청이 수락됨 → 보낸 사람 (BR-26, FR-NOTI-08). */
    public static NotificationMessage messageRequestAccepted(long senderId, long requestId, String accepterNickname) {
        return request(senderId, NotificationType.MESSAGE_REQUEST_ACCEPTED, "메시지 요청이 수락됐어요",
                accepterNickname + "님이 메시지 요청을 수락했어요.", requestId);
    }

    /** 연합 요청이 옴 → 상대 클럽장 (PRD v2 BR-50). */
    public static NotificationMessage allianceRequested(long leaderId, long clubId, String fromClubName) {
        return club(leaderId, NotificationType.ALLIANCE_REQUESTED, "연합 요청이 왔어요",
                fromClubName + subjectParticle(fromClubName) + " 연합을 요청했어요. 7일 안에 답해 주세요.", clubId);
    }

    /** 보낸 연합 요청이 수락됨 → 요청한 클럽의 클럽장 (PRD v2 BR-50). */
    public static NotificationMessage allianceAccepted(long leaderId, long clubId, String partnerClubName) {
        return club(leaderId, NotificationType.ALLIANCE_ACCEPTED, "연합이 맺어졌어요",
                partnerClubName + subjectParticle(partnerClubName) + " 연합 요청을 수락했어요.", clubId);
    }

    /** 연합이 풀림 → 상대 클럽장 (PRD v2 BR-53). 상대 클럽이 해체돼서 풀린 때도 같다. */
    public static NotificationMessage allianceEnded(long leaderId, long clubId, String partnerClubName) {
        return club(leaderId, NotificationType.ALLIANCE_ENDED, "연합이 풀렸어요",
                "우리 클럽과 " + partnerClubName + "의 연합이 풀렸어요.", clubId);
    }

    /** 가입 신청이 옴 → 클럽장과 운영진 (PRD v2 BR-33, BR-108). */
    public static NotificationMessage clubJoinRequested(long staffId, long clubId, String clubName,
                                                        String applicantNickname) {
        return club(staffId, NotificationType.CLUB_JOIN_REQUESTED, "가입 신청이 왔어요",
                applicantNickname + "님이 " + clubName + " 가입을 신청했어요.", clubId);
    }

    /** 가입 신청이 승인됨 → 신청한 사람 (PRD v2 BR-108). */
    public static NotificationMessage clubJoinApproved(long applicantId, long clubId, String clubName) {
        return club(applicantId, NotificationType.CLUB_JOIN_APPROVED, "가입이 승인됐어요",
                clubName + " 멤버가 됐어요.", clubId);
    }

    /** 가입 신청이 거절됨 → 신청한 사람. 다시 신청할 수 있다 (PRD v2 BR-38, BR-108). */
    public static NotificationMessage clubJoinRejected(long applicantId, long clubId, String clubName) {
        return club(applicantId, NotificationType.CLUB_JOIN_REJECTED, "가입이 거절됐어요",
                clubName + " 가입 신청이 거절됐어요. 다시 신청할 수 있어요.", clubId);
    }

    /**
     * 강퇴됨 → 강퇴된 사람 (PRD v2 BR-46, BR-108).
     *
     * @param cancelledPosts 같이 취소된 시작 전 모임 참가의 수
     */
    public static NotificationMessage clubKicked(long userId, long clubId, String clubName, int cancelledPosts) {
        String body = clubName + "에서 강퇴됐어요.";
        if (cancelledPosts > 0) {
            body += " 참가하기로 한 클럽 모임 " + cancelledPosts + "개도 취소됐어요.";
        }
        return club(userId, NotificationType.CLUB_KICKED, "클럽에서 강퇴됐어요", body, clubId);
    }

    /** 클럽장을 넘겨받거나 운영진으로 지정·해제됨 → 본인 (PRD v2 BR-43, BR-45, BR-108). role은 바뀐 뒤의 역할이다. */
    public static NotificationMessage clubRoleChanged(long userId, long clubId, String clubName, ClubRole role) {
        String body = switch (role) {
            case LEADER -> clubName + "의 클럽장이 됐어요.";
            case STAFF -> clubName + "의 운영진이 됐어요.";
            case MEMBER -> clubName + "의 운영진에서 해제됐어요.";
        };
        return club(userId, NotificationType.CLUB_ROLE_CHANGED, "클럽 역할이 바뀌었어요", body, clubId);
    }

    /** 그 모임의 출석 기록 대리인으로 지정·해제됨 → 본인 (PRD v2 BR-54, BR-108). */
    public static NotificationMessage deputyChanged(long userId, long clubId, long postId, String postTitle,
                                                    boolean assigned) {
        return game(userId, NotificationType.CLUB_ROLE_CHANGED,
                assigned ? "출석 기록 대리인이 됐어요" : "출석 기록 대리인에서 해제됐어요",
                assigned ? postTitle + "의 출석을 대신 기록해 주세요. 모임이 끝나면 기록할 수 있어요."
                        : postTitle + "의 출석은 이제 기록하지 않아도 돼요.", clubId, postId);
    }

    /**
     * 출석을 기록해 달라는 요청 → 대리인, 없으면 클럽장 (PRD v2 BR-108).
     *
     * @param needsDeputy 클럽장이 참가하지 않았는데 대리인도 없다. 클럽장이 대리인부터 정해야 한다
     * @param again       기한이 얼마 남지 않아 한 번 더 알리는 것인지
     */
    public static NotificationMessage attendanceRequested(long userId, long clubId, long postId, String postTitle,
                                                          Instant deadline, boolean needsDeputy, boolean again) {
        String body = (again ? postTitle + "의 출석을 아직 기록하지 않았어요. "
                : postTitle + subjectParticle(postTitle) + " 끝났어요. ")
                + shortDateTime(deadline) + "까지 " + (needsDeputy ? "대리인을 정해 " : "") + "출석을 기록해 주세요.";
        return game(userId, NotificationType.ATTENDANCE_REQUESTED, "출석을 기록해 주세요", body, clubId, postId);
    }

    /** 노쇼로 기록됨 → 본인. 고칠 수 있는 기한을 같이 알린다 (PRD v2 BR-55, BR-108). 개인 모임은 clubId가 null이다 */
    public static NotificationMessage noShow(long userId, Long clubId, long postId, String postTitle,
                                             Instant deadline) {
        return game(userId, NotificationType.ATTENDANCE_NO_SHOW, "노쇼로 기록됐어요",
                postTitle + "에 노쇼로 기록됐어요. 잘못됐다면 " + shortDateTime(deadline) + " 전에 "
                        + (clubId == null ? "방장" : "클럽") + "에 고쳐 달라고 해 주세요.", clubId, postId);
    }

    /** 참가자 절반 이상이 방장이 안 왔다고 알렸다 → 방장 */
    public static NotificationMessage hostAbsent(long userId, Long clubId, long postId, String postTitle) {
        return game(userId, NotificationType.ATTENDANCE_NO_SHOW, "노쇼로 기록됐어요",
                postTitle + "에 방장이 오지 않았다고 참가자 절반 이상이 알려서 노쇼로 기록됐어요.", clubId, postId);
    }

    /** 활약 평가가 열림 → 출석한 참가자 (PRD v2 BR-59, BR-108). */
    public static NotificationMessage reviewOpened(long userId, long clubId, long postId, String postTitle,
                                                   Instant deadline) {
        return game(userId, NotificationType.REVIEW_OPENED, "활약 평가가 열렸어요",
                postTitle + "에서 함께한 사람을 " + shortDateTime(deadline) + "까지 평가해 주세요.", clubId, postId);
    }

    /** 평가가 끝나고 MVP로 뽑힘 → 본인 (PRD v2 BR-61, BR-108). */
    public static NotificationMessage mvpSelected(long userId, long clubId, long postId, String postTitle) {
        return game(userId, NotificationType.MVP_SELECTED, "MVP로 뽑혔어요",
                postTitle + "의 MVP로 뽑혔어요.", clubId, postId);
    }

    /** OWN 등급이 오르거나 내림 → 본인 (PRD v2 BR-105, BR-108). */
    public static NotificationMessage ownLevelChanged(long userId, Sport sport, Level before, Level after) {
        boolean up = after.compareTo(before) > 0;
        return new NotificationMessage(userId, NotificationType.OWN_LEVEL_CHANGED,
                up ? "OWN 등급이 올랐어요" : "OWN 등급이 내려갔어요",
                sport.displayName() + " OWN 등급이 " + levelName(before) + "에서 " + levelName(after) + "으로 "
                        + (up ? "올랐어요." : "내려갔어요."), null, null, null);
    }

    /**
     * 댓글이나 단체 채팅이 걸려 경고를 받음 → 본인 (PRD v2 BR-79, BR-108). 걸린 글 원문은 넣지 않는다 (BR-85).
     *
     * @param categories 걸린 항목. 하나 이상
     */
    public static NotificationMessage moderationWarned(long userId, FlaggedSource source,
                                                       Set<ModerationCategory> categories) {
        return new NotificationMessage(userId, NotificationType.MODERATION_WARNED, "경고를 받았어요",
                sourceName(source) + " 걸려서 경고를 받았어요. 항목: " + categoryNames(categories)
                        + ". 또 걸리면 한동안 댓글과 채팅을 쓸 수 없어요.", null, null, null);
    }

    /** 타임아웃을 받음 → 본인 (PRD v2 BR-80, BR-108). 걸린 글 원문은 넣지 않는다 (BR-85). */
    public static NotificationMessage userTimedOut(long userId, FlaggedSource source,
                                                   Set<ModerationCategory> categories, Instant until) {
        return new NotificationMessage(userId, NotificationType.USER_TIMED_OUT, "댓글과 채팅이 막혔어요",
                sourceName(source) + " 걸려서 " + shortDateTime(until) + "까지 댓글과 채팅을 쓸 수 없어요. 항목: "
                        + categoryNames(categories) + ".", null, null, null);
    }

    /** 타임아웃 해제 요청이 옴 → 클럽장 (PRD v2 BR-83, BR-108). */
    public static NotificationMessage timeoutReleaseRequested(long leaderId, long clubId, String clubName,
                                                              String requesterNickname) {
        return club(leaderId, NotificationType.TIMEOUT_RELEASE_REQUESTED, "타임아웃 해제 요청이 왔어요",
                requesterNickname + "님이 " + clubName + "에서 타임아웃을 풀어 달라고 요청했어요.", clubId);
    }

    /** 클럽장이 해제 요청을 처리함 → 요청한 사람 (PRD v2 BR-83, BR-108). */
    public static NotificationMessage timeoutReleaseDecided(long requesterId, long clubId, String clubName,
                                                            boolean released) {
        return club(requesterId, NotificationType.TIMEOUT_RELEASE_DECIDED,
                released ? "타임아웃이 풀렸어요" : "타임아웃이 그대로예요",
                released ? clubName + "에서 다시 댓글과 채팅을 쓸 수 있어요."
                        : clubName + " 클럽장이 타임아웃을 그대로 두기로 했어요.", clubId);
    }

    private static String sourceName(FlaggedSource source) {
        return switch (source) {
            case COMMENT -> "참가자 댓글이";
            case GROUP_CHAT -> "단체 채팅이";
        };
    }

    private static String categoryNames(Set<ModerationCategory> categories) {
        return categories.stream().sorted().map(category -> switch (category) {
            case INSULT -> "욕설·모욕";
            case HATE -> "비하";
            case SEXUAL -> "성적인 내용";
            case PERSONAL_INFO -> "개인정보·사적 접근";
        }).collect(Collectors.joining(", "));
    }

    private static String levelName(Level level) {
        return switch (level) {
            case ENTRY -> "입문";
            case BEGINNER -> "초급";
            case INTERMEDIATE -> "중급";
            case ADVANCED -> "고급";
        };
    }

    private static NotificationMessage game(long userId, NotificationType type, String title, String body, Long clubId,
                                            long postId) {
        return new NotificationMessage(userId, type, title, body, postId, null, clubId);
    }

    private static NotificationMessage club(long userId, NotificationType type, String title, String body,
                                            long clubId) {
        return new NotificationMessage(userId, type, title, body, null, null, clubId);
    }

    private static NotificationMessage post(long userId, NotificationType type, String title, String body,
                                            long postId) {
        return new NotificationMessage(userId, type, title, body, postId, null);
    }

    private static NotificationMessage request(long userId, NotificationType type, String title, String body,
                                               long requestId) {
        return new NotificationMessage(userId, type, title, body, null, requestId);
    }

    /** "12/14(일) 14:00" (서울 시간) */
    static String shortDateTime(Instant instant) {
        OffsetDateTime seoul = ClockConfig.toSeoul(instant);
        return String.format(Locale.ROOT, "%d/%d(%s) %02d:%02d", seoul.getMonthValue(), seoul.getDayOfMonth(),
                seoul.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.KOREAN),
                seoul.getHour(), seoul.getMinute());
    }

    /** "14:00로"(열네 시로), "14:30으로"(삼십 분으로). 분이 0이 아니면 '분'으로 끝나 받침이 있다 */
    static String directionParticle(Instant instant) {
        return ClockConfig.toSeoul(instant).getMinute() == 0 ? "로" : "으로";
    }

    /** 마지막 글자에 받침이 있으면 "이", 없으면 "가". 한글이 아니면 "이(가)" */
    static String subjectParticle(String word) {
        if (word.isEmpty()) {
            return "이(가)";
        }
        char last = word.charAt(word.length() - 1);
        if (last < '가' || last > '힣') {
            return "이(가)";
        }
        return (last - '가') % 28 == 0 ? "가" : "이";
    }

    /** 이모지 같은 서로게이트 쌍을 가르지 않게 자른다 */
    static String cut(String text, int max) {
        if (text.length() <= max) {
            return text;
        }
        int end = max - 1;
        if (Character.isHighSurrogate(text.charAt(end - 1))) {
            end--;
        }
        return text.substring(0, end) + "…";
    }
}
