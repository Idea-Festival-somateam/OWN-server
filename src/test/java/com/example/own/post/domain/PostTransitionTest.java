package com.example.own.post.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.own.support.GwangjuRegions;
import com.example.own.user.domain.Sport;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * PRD 6.2 전이표의 모든 칸과 6.3 허용되지 않는 전이 (FR-STATE-01).
 * 시간은 고정한 NOW 기준이고, 글은 정원 6, 시작 NOW+1일, 종료 시작+2시간, 마감 NOW+12시간(미래)이다.
 */
class PostTransitionTest {

    static final Instant NOW = Instant.parse("2026-12-10T00:00:00Z");
    static final Instant START = NOW.plus(Duration.ofDays(1));
    static final Instant DEADLINE = NOW.plus(Duration.ofHours(12));

    private Post post(PostStatus status, ClosedReason reason, int confirmed) {
        Post post = Post.create(7, "제목", Sport.BADMINTON, null, GwangjuRegions.BUK_GU, "장소", START, START.plusSeconds(7200),
                DEADLINE, 6, PostConditions.NONE, List.of(), "설명", NOW);
        ReflectionTestUtils.setField(post, "status", status);
        ReflectionTestUtils.setField(post, "closedReason", reason);
        ReflectionTestUtils.setField(post, "confirmedCount", confirmed);
        return post;
    }

    private static void assertState(Post post, PostStatus status, ClosedReason reason) {
        assertThat(post.getStatus()).isEqualTo(status);
        assertThat(post.getClosedReason()).isEqualTo(reason);
    }

    private static void assertRejected(Runnable action) {
        assertThatThrownBy(action::run).isInstanceOf(IllegalPostTransitionException.class);
    }

    // ── 6.2 허용되는 전이 (표의 칸마다 하나) ──

    @Test
    void 모집_중_참가_확정으로_정원_도달이면_모집_완료_정원() {
        Post post = post(PostStatus.OPEN, null, 5);
        post.confirmParticipant(NOW);
        assertState(post, PostStatus.CLOSED, ClosedReason.CAPACITY);
        assertThat(post.getConfirmedCount()).isEqualTo(6);
    }

    @Test
    void 참가_확정으로_정원에_못_닿으면_모집_중_그대로() {
        Post post = post(PostStatus.OPEN, null, 3);
        post.confirmParticipant(NOW);
        assertState(post, PostStatus.OPEN, null);
        assertThat(post.getConfirmedCount()).isEqualTo(4);
    }

    @Test
    void 모집_중_마감_시간_도달이면_모집_완료_마감() {
        Post post = post(PostStatus.OPEN, null, 3);
        assertThat(post.autoClose(DEADLINE)).isTrue();
        assertState(post, PostStatus.CLOSED, ClosedReason.DEADLINE);
    }

    @Test
    void 모집_완료_정원_참가_취소로_자리가_나면_마감_전이므로_모집_중() {
        Post post = post(PostStatus.CLOSED, ClosedReason.CAPACITY, 6);
        post.cancelParticipant(NOW);
        assertState(post, PostStatus.OPEN, null);
        assertThat(post.getConfirmedCount()).isEqualTo(5);
    }

    @Test
    void 모집_완료_정원_정원_변경으로_자리가_나면_마감_전이므로_모집_중() {
        Post post = post(PostStatus.CLOSED, ClosedReason.CAPACITY, 6);
        post.changeCapacity(8, NOW);
        assertState(post, PostStatus.OPEN, null);
    }

    @Test
    void 모집_중_정원_변경으로_정원이_확정_인원과_같아지면_모집_완료_정원() {
        Post post = post(PostStatus.OPEN, null, 3);
        post.changeCapacity(3, NOW);
        assertState(post, PostStatus.CLOSED, ClosedReason.CAPACITY);
    }

    @Test
    void 모집_완료_마감_일정_변경으로_마감이_미래가_되고_자리가_남고_재모집을_고르면_모집_중() {
        Post post = post(PostStatus.CLOSED, ClosedReason.DEADLINE, 3);
        boolean reopened = post.changeSchedule(START, START.plusSeconds(7200), DEADLINE, GwangjuRegions.BUK_GU, "장소", true, NOW);
        assertThat(reopened).isTrue();
        assertState(post, PostStatus.OPEN, null);
    }

    @Test
    void 모집_중_일정_변경으로_마감이_과거가_되면_모집_완료_마감() {
        Post post = post(PostStatus.OPEN, null, 3);
        post.changeSchedule(START, START.plusSeconds(7200), NOW.minusSeconds(1), GwangjuRegions.BUK_GU, "장소", null, NOW);
        assertState(post, PostStatus.CLOSED, ClosedReason.DEADLINE);
    }

    @Test
    void 모집_중_작성자_취소면_모집_취소() {
        Post post = post(PostStatus.OPEN, null, 3);
        post.cancel(NOW);
        assertState(post, PostStatus.CANCELLED, null);
    }

    @Test
    void 모집_완료의_작성자_취소도_모집_취소가_되고_닫힌_사유는_지워진다() {
        for (ClosedReason reason : ClosedReason.values()) {
            Post post = post(PostStatus.CLOSED, reason, 3);
            post.cancel(NOW);
            assertState(post, PostStatus.CANCELLED, null);
        }
    }

    @Test
    void 모집_완료_종료_시간_도달이면_종료이고_닫힌_사유는_지워진다() {
        for (ClosedReason reason : ClosedReason.values()) {
            Post post = post(PostStatus.CLOSED, reason, 3);
            assertThat(post.autoEnd(START.plusSeconds(7200))).isTrue();
            assertState(post, PostStatus.ENDED, null);
        }
    }

    @Test
    void 모집_중_종료_시간_도달이면_종료_자동_마감_누락의_경우() {
        Post post = post(PostStatus.OPEN, null, 3);
        assertThat(post.autoEnd(START.plusSeconds(7200))).isTrue();
        assertState(post, PostStatus.ENDED, null);
    }

    // ── 6.3 허용되지 않는 전이 ──

    @Test
    void 모집_취소에서는_어떤_상태로도_갈_수_없다() {
        for (PostTransition t : PostTransition.values()) {
            Post post = post(PostStatus.CANCELLED, null, 3);
            assertThat(t.allowedFrom(post.getStatus(), post.getClosedReason())).as(t.name()).isFalse();
        }
        assertRejected(() -> post(PostStatus.CANCELLED, null, 3).cancel(NOW));
        assertRejected(() -> post(PostStatus.CANCELLED, null, 3).confirmParticipant(NOW));
        Post cancelled = post(PostStatus.CANCELLED, null, 3);
        assertThat(cancelled.autoClose(DEADLINE)).isFalse();
        assertThat(cancelled.autoEnd(START.plusSeconds(7200))).isFalse();
        cancelled.changeCapacity(10, NOW);
        cancelled.changeSchedule(START, START.plusSeconds(7200), null, GwangjuRegions.BUK_GU, "장소", true, NOW);
        assertState(cancelled, PostStatus.CANCELLED, null);
    }

    @Test
    void 종료에서는_어떤_상태로도_갈_수_없다() {
        for (PostTransition t : PostTransition.values()) {
            assertThat(t.allowedFrom(PostStatus.ENDED, null)).as(t.name()).isFalse();
        }
        assertRejected(() -> post(PostStatus.ENDED, null, 3).cancel(NOW));
        Post ended = post(PostStatus.ENDED, null, 3);
        assertThat(ended.autoClose(DEADLINE)).isFalse();
        assertThat(ended.autoEnd(START.plusSeconds(7200))).isFalse();
        ended.changeCapacity(10, NOW);
        ended.changeSchedule(START, START.plusSeconds(7200), null, GwangjuRegions.BUK_GU, "장소", true, NOW);
        assertState(ended, PostStatus.ENDED, null);
    }

    @Test
    void 모집_완료_마감은_참가_취소로_모집_중이_되지_않는다() {
        Post post = post(PostStatus.CLOSED, ClosedReason.DEADLINE, 3);
        post.cancelParticipant(NOW);
        assertState(post, PostStatus.CLOSED, ClosedReason.DEADLINE);
        assertThat(post.getConfirmedCount()).isEqualTo(2);
    }

    @Test
    void 모집_완료_마감은_정원을_늘려도_모집_중이_되지_않는다() {
        Post post = post(PostStatus.CLOSED, ClosedReason.DEADLINE, 3);
        post.changeCapacity(10, NOW);
        assertState(post, PostStatus.CLOSED, ClosedReason.DEADLINE);
    }

    @Test
    void 모집_완료_마감은_재모집을_고르지_않으면_일정을_바꿔도_닫힌_채다() {
        Post post = post(PostStatus.CLOSED, ClosedReason.DEADLINE, 3);
        assertThat(post.changeSchedule(START, START.plusSeconds(7200), DEADLINE, GwangjuRegions.BUK_GU, "장소", false, NOW)).isFalse();
        assertThat(post.changeSchedule(START, START.plusSeconds(7200), DEADLINE, GwangjuRegions.BUK_GU, "장소", null, NOW)).isFalse();
        assertState(post, PostStatus.CLOSED, ClosedReason.DEADLINE);
    }

    @Test
    void 모집_완료_마감은_정원이_다_찼으면_재모집을_골라도_모집_중이_되지_않는다() {
        Post post = post(PostStatus.CLOSED, ClosedReason.DEADLINE, 6);
        assertThat(post.changeSchedule(START, START.plusSeconds(7200), DEADLINE, GwangjuRegions.BUK_GU, "장소", true, NOW)).isFalse();
        assertState(post, PostStatus.CLOSED, ClosedReason.DEADLINE);
    }

    @Test
    void 마감_시간이_이미_지났으면_어떤_경우에도_모집_중으로_돌아가지_않는다() {
        Instant afterDeadline = DEADLINE.plusSeconds(1);

        Post byParticipant = post(PostStatus.CLOSED, ClosedReason.CAPACITY, 6);
        byParticipant.cancelParticipant(afterDeadline);
        assertState(byParticipant, PostStatus.CLOSED, ClosedReason.CAPACITY);

        Post byCapacity = post(PostStatus.CLOSED, ClosedReason.CAPACITY, 6);
        byCapacity.changeCapacity(10, afterDeadline);
        assertState(byCapacity, PostStatus.CLOSED, ClosedReason.CAPACITY);

        // 마감 시간 정각도 지난 것으로 본다
        Post atDeadline = post(PostStatus.CLOSED, ClosedReason.CAPACITY, 6);
        atDeadline.cancelParticipant(DEADLINE);
        assertState(atDeadline, PostStatus.CLOSED, ClosedReason.CAPACITY);
    }

    @Test
    void 전이_표에_없는_호출은_거부하고_상태는_그대로다() {
        // 모집 완료(정원)에서 마감 시간이 도달해도 전이표에 없다
        Post closed = post(PostStatus.CLOSED, ClosedReason.CAPACITY, 6);
        assertThat(closed.autoClose(DEADLINE.plusSeconds(1))).isFalse();
        assertState(closed, PostStatus.CLOSED, ClosedReason.CAPACITY);

        // 이미 정원이 찬 글에 참가를 확정할 수 없다
        assertRejected(() -> post(PostStatus.OPEN, null, 6).confirmParticipant(NOW));
        // 모집 완료인 글에는 참가를 확정할 수 없다
        assertRejected(() -> post(PostStatus.CLOSED, ClosedReason.DEADLINE, 3).confirmParticipant(NOW));
        // 작성자만 있는 글에는 취소할 참가자가 없다
        assertRejected(() -> post(PostStatus.OPEN, null, 1).cancelParticipant(NOW));
    }

    @Test
    void 거부된_전이는_확정_인원도_바꾸지_않는다() {
        Post full = post(PostStatus.OPEN, null, 6);
        assertRejected(() -> full.confirmParticipant(NOW));
        assertThat(full.getConfirmedCount()).isEqualTo(6);

        Post onlyAuthor = post(PostStatus.OPEN, null, 1);
        assertRejected(() -> onlyAuthor.cancelParticipant(NOW));
        assertThat(onlyAuthor.getConfirmedCount()).isEqualTo(1);
    }

    // ── 전이표에 모든 칸이 있는지 (표와 enum이 어긋나지 않게) ──

    @Test
    void 전이표는_PRD_6_2의_모든_칸을_담고_있다() {
        assertThat(PostTransition.values()).hasSize(11);
        // 모집 취소·종료로 가는 전이와 모집 중으로 가는 전이는 각각 표의 칸 수와 같다
        assertThat(List.of(PostTransition.values()).stream().filter(t -> t.to() == PostStatus.OPEN)).hasSize(3);
        assertThat(List.of(PostTransition.values()).stream().filter(t -> t.to() == PostStatus.CANCELLED)).hasSize(2);
        assertThat(List.of(PostTransition.values()).stream().filter(t -> t.to() == PostStatus.ENDED)).hasSize(2);
        assertThat(List.of(PostTransition.values()).stream().filter(t -> t.to() == PostStatus.CLOSED)).hasSize(4);
    }

    // ── 서버 시간으로 다시 판단 ──

    @Test
    void 서버_시간_기준_상태는_저장된_값을_바꾸지_않는다() {
        Post post = post(PostStatus.OPEN, null, 3);

        assertThat(post.effectiveState(DEADLINE)).isEqualTo(new PostState(PostStatus.CLOSED, ClosedReason.DEADLINE));
        assertThat(post.effectiveState(START.plusSeconds(7200))).isEqualTo(new PostState(PostStatus.ENDED, null));
        assertThat(post.effectiveState(DEADLINE.minusSeconds(1))).isEqualTo(new PostState(PostStatus.OPEN, null));
        assertThat(post.getStatus()).isEqualTo(PostStatus.OPEN);
    }

    @Test
    void 변경할_수_있는_글은_모집_취소와_종료가_아니고_종료_시간_전이다() {
        Instant beforeEnd = START.plusSeconds(7199);
        assertThat(post(PostStatus.OPEN, null, 3).isChangeable(beforeEnd)).isTrue();
        assertThat(post(PostStatus.CLOSED, ClosedReason.CAPACITY, 6).isChangeable(beforeEnd)).isTrue();
        assertThat(post(PostStatus.OPEN, null, 3).isChangeable(START.plusSeconds(7200))).isFalse();
        assertThat(post(PostStatus.CANCELLED, null, 3).isChangeable(NOW)).isFalse();
        assertThat(post(PostStatus.ENDED, null, 3).isChangeable(NOW)).isFalse();
    }
}
