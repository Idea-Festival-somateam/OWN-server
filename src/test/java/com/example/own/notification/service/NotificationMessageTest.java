package com.example.own.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.own.notification.domain.Notification;
import com.example.own.notification.domain.NotificationType;
import com.example.own.post.domain.ClosedReason;
import com.example.own.user.domain.Level;
import com.example.own.user.domain.Sport;
import java.time.Instant;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.Test;

/** 알림 종류별 받는 사람·문구·연결 대상 (contracts/api/05-mypage-notification.md). */
class NotificationMessageTest {

    @Test
    void 일정_변경은_계약_예시와_같은_형식이다() {
        NotificationMessage message = NotificationMessage.scheduleChanged(12, 42, "주말 배드민턴 초보 모임",
                OffsetDateTime.parse("2026-12-13T14:00:00+09:00").toInstant());

        assertThat(message.userId()).isEqualTo(12);
        assertThat(message.type()).isEqualTo(NotificationType.SCHEDULE_CHANGED);
        assertThat(message.title()).isEqualTo("일정이 바뀌었어요");
        assertThat(message.body()).isEqualTo("주말 배드민턴 초보 모임이 12/13(일) 14:00로 바뀌었어요.");
        assertThat(message.postId()).isEqualTo(42L);
        assertThat(message.requestId()).isNull();
    }

    @Test
    void 일정_변경_시각은_서울_시간으로_적는다() {
        // UTC 12/12 15:30 = 서울 12/13(일) 00:30
        NotificationMessage message = NotificationMessage.scheduleChanged(12, 42, "새벽 러닝",
                OffsetDateTime.parse("2026-12-12T15:30:00Z").toInstant());

        assertThat(message.body()).isEqualTo("새벽 러닝이 12/13(일) 00:30으로 바뀌었어요.");
    }

    @Test
    void 분이_0이_아니면_으로를_붙인다() {
        NotificationMessage message = NotificationMessage.scheduleChanged(12, 42, "농구",
                OffsetDateTime.parse("2026-12-13T14:30:00+09:00").toInstant());

        assertThat(message.body()).isEqualTo("농구가 12/13(일) 14:30으로 바뀌었어요.");
    }

    @Test
    void 자를_때_이모지를_가르지_않는다() {
        String text = "가".repeat(8) + "😀😀";  // 길이 12 (이모지는 두 칸)

        assertThat(NotificationMessage.cut(text, 10)).isEqualTo("가".repeat(8) + "…");
        assertThat(NotificationMessage.cut(text, 11)).isEqualTo("가".repeat(8) + "😀…");
        assertThat(NotificationMessage.cut(text, 12)).isEqualTo(text);
    }

    @Test
    void 받침이_없으면_가를_붙인다() {
        assertThat(NotificationMessage.subjectParticle("농구")).isEqualTo("가");
        assertThat(NotificationMessage.subjectParticle("모임")).isEqualTo("이");
        assertThat(NotificationMessage.subjectParticle("Tennis")).isEqualTo("이(가)");
        assertThat(NotificationMessage.subjectParticle("모임 2")).isEqualTo("이(가)");
    }

    @Test
    void 작성자에게_가는_알림() {
        NotificationMessage confirmed = NotificationMessage.participationConfirmed(7, 42, "배드민턴", "스매시");
        NotificationMessage cancelled = NotificationMessage.participationCancelled(7, 42, "배드민턴", "스매시");
        NotificationMessage full = NotificationMessage.postClosed(7, 42, "배드민턴", ClosedReason.CAPACITY);
        NotificationMessage deadline = NotificationMessage.postClosed(7, 42, "배드민턴", ClosedReason.DEADLINE);

        assertThat(confirmed.type()).isEqualTo(NotificationType.PARTICIPATION_CONFIRMED);
        assertThat(confirmed.body()).isEqualTo("스매시님이 배드민턴에 참가했어요.");
        assertThat(cancelled.type()).isEqualTo(NotificationType.PARTICIPATION_CANCELLED);
        assertThat(cancelled.body()).isEqualTo("스매시님이 배드민턴 참가를 취소했어요.");
        assertThat(full.type()).isEqualTo(NotificationType.POST_CLOSED);
        assertThat(full.body()).isEqualTo("배드민턴 정원이 다 차서 모집이 끝났어요.");
        assertThat(deadline.body()).isEqualTo("배드민턴 마감 시간이 돼서 모집이 끝났어요.");
        assertThat(confirmed.userId()).isEqualTo(7);
        assertThat(full.postId()).isEqualTo(42L);
    }

    @Test
    void 모집_취소는_사유가_있으면_붙인다() {
        assertThat(NotificationMessage.postCancelled(12, 42, "배드민턴", "비가 와서 취소해요").body())
                .isEqualTo("배드민턴 모집이 취소됐어요. 사유: 비가 와서 취소해요");
        assertThat(NotificationMessage.postCancelled(12, 42, "배드민턴", null).body())
                .isEqualTo("배드민턴 모집이 취소됐어요.");
        assertThat(NotificationMessage.postCancelled(12, 42, "배드민턴", "  ").body())
                .isEqualTo("배드민턴 모집이 취소됐어요.");
    }

    @Test
    void 메시지_요청_알림은_requestId만_있다() {
        NotificationMessage received = NotificationMessage.messageRequestReceived(12, 501, "셔틀콕");
        NotificationMessage accepted = NotificationMessage.messageRequestAccepted(7, 501, "스매시");

        assertThat(received.type()).isEqualTo(NotificationType.MESSAGE_REQUEST_RECEIVED);
        assertThat(received.requestId()).isEqualTo(501L);
        assertThat(received.postId()).isNull();
        assertThat(received.body()).isEqualTo("셔틀콕님이 메시지 요청을 보냈어요.");
        assertThat(accepted.type()).isEqualTo(NotificationType.MESSAGE_REQUEST_ACCEPTED);
        assertThat(accepted.userId()).isEqualTo(7);
        assertThat(accepted.body()).isEqualTo("스매시님이 메시지 요청을 수락했어요.");
    }

    @Test
    void 본문이_길면_컬럼_길이에_맞게_자른다() {
        // 글 제목 40자 + 취소 사유 100자여도 저장할 수 있어야 한다
        String reason = "가".repeat(300);
        NotificationMessage message = NotificationMessage.postCancelled(12, 42, "나".repeat(40), reason);

        assertThat(message.body()).hasSize(Notification.BODY_MAX).endsWith("…");
    }

    @Test
    void 연합_알림은_받는_사람의_클럽을_담는다() {
        NotificationMessage requested = NotificationMessage.allianceRequested(12, 7, "북구셔틀콕");
        NotificationMessage ended = NotificationMessage.allianceEnded(12, 7, "광산버디");

        assertThat(requested.clubId()).isEqualTo(7);
        assertThat(requested.postId()).isNull();
        assertThat(requested.requestId()).isNull();
        assertThat(requested.body()).isEqualTo("북구셔틀콕이 연합을 요청했어요. 7일 안에 답해 주세요.");
        assertThat(NotificationMessage.allianceAccepted(12, 7, "광산버디").body())
                .isEqualTo("광산버디가 연합 요청을 수락했어요.");
        assertThat(ended.body()).isEqualTo("우리 클럽과 광산버디의 연합이 풀렸어요.");
    }

    @Test
    void 강퇴_알림은_같이_취소된_모임이_있을_때만_그_수를_적는다() {
        assertThat(NotificationMessage.clubKicked(12, 7, "북구셔틀콕", 0).body()).isEqualTo("북구셔틀콕에서 강퇴됐어요.");
        assertThat(NotificationMessage.clubKicked(12, 7, "북구셔틀콕", 2).body())
                .isEqualTo("북구셔틀콕에서 강퇴됐어요. 참가하기로 한 클럽 모임 2개도 취소됐어요.");
    }

    @Test
    void 경기_기록_알림은_모집글과_클럽을_같이_담고_OWN_등급_알림은_아무것도_담지_않는다() {
        Instant deadline = OffsetDateTime.parse("2026-12-15T16:00:00+09:00").toInstant();
        NotificationMessage requested = NotificationMessage.attendanceRequested(12, 7, 42, "정기 모임", deadline, false,
                false);
        NotificationMessage up = NotificationMessage.ownLevelChanged(12, Sport.BADMINTON, Level.BEGINNER,
                Level.INTERMEDIATE);

        assertThat(requested.postId()).isEqualTo(42);
        assertThat(requested.clubId()).isEqualTo(7);
        assertThat(requested.body()).isEqualTo("정기 모임이 끝났어요. 12/15(화) 16:00까지 출석을 기록해 주세요.");
        assertThat(NotificationMessage.attendanceRequested(12, 7, 42, "정기 모임", deadline, true, true).body())
                .isEqualTo("정기 모임의 출석을 아직 기록하지 않았어요. 12/15(화) 16:00까지 대리인을 정해 출석을 기록해 주세요.");
        assertThat(NotificationMessage.noShow(12, 7L, 42, "정기 모임", deadline).body())
                .isEqualTo("정기 모임에 노쇼로 기록됐어요. 잘못됐다면 12/15(화) 16:00 전에 클럽에 고쳐 달라고 해 주세요.");
        assertThat(up.body()).isEqualTo("배드민턴 OWN 등급이 초급에서 중급으로 올랐어요.");
        assertThat(up.postId()).isNull();
        assertThat(up.clubId()).isNull();
        assertThat(NotificationMessage.ownLevelChanged(12, Sport.TENNIS, Level.BEGINNER, Level.ENTRY).title())
                .isEqualTo("OWN 등급이 내려갔어요");
    }

    @Test
    void 연결_대상은_종류에_맞아야_한다() {
        assertThatThrownBy(() -> new NotificationMessage(1, NotificationType.POST_CLOSED, "t", "b", 1L, 2L))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new NotificationMessage(1, NotificationType.POST_CLOSED, "t", "b", null, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new NotificationMessage(1, NotificationType.OWN_LEVEL_CHANGED, "t", "b", 1L, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void 자동_홍보_알림은_문구가_200자여도_받은_수가_잘리지_않는다() {
        NotificationMessage message = NotificationMessage.promotionSent(1, 2, "가".repeat(200), 30, 10, true);

        assertThat(message.body()).endsWith("(개인 30명, 클럽 10곳에 보냈어요)").hasSizeLessThanOrEqualTo(255);
        assertThat(message.aiGenerated()).isTrue();
    }
}
