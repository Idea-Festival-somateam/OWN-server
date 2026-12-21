package com.example.own.post.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.own.global.error.ErrorCode;
import com.example.own.user.domain.Region;
import com.example.own.user.domain.Sport;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** 참가 신청이 막히는 이유와 그 순서 (PRD BR-09). */
class JoinCheckTest {

    static final Instant NOW = Instant.parse("2026-12-10T00:00:00Z");
    static final Instant START = NOW.plus(Duration.ofDays(3));
    static final long AUTHOR = 7;

    private Post post() {
        return Post.create(AUTHOR, "제목", Sport.BADMINTON, null, Region.BUK_GU, "장소", START, START.plusSeconds(7200),
                null, 6, PostConditions.NONE, List.of(), "설명", NOW);
    }

    @Test
    void 모집_중이고_마감_전이고_남이면_신청할_수_있다() {
        assertThat(JoinCheck.blockedBy(post(), 12L, NOW)).isEmpty();
    }

    @Test
    void 로그인하지_않은_사람도_모집글_자체로는_신청할_수_있다고_본다() {
        assertThat(JoinCheck.blockedBy(post(), null, NOW)).isEmpty();
    }

    @Test
    void 내_글이면_OWN_POST() {
        assertThat(JoinCheck.blockedBy(post(), AUTHOR, NOW)).contains(ErrorCode.OWN_POST);
    }

    @Test
    void 모집_중이_아니면_POST_NOT_OPEN() {
        for (PostStatus status : new PostStatus[] {PostStatus.CLOSED, PostStatus.CANCELLED, PostStatus.ENDED}) {
            Post post = post();
            ReflectionTestUtils.setField(post, "status", status);
            assertThat(JoinCheck.blockedBy(post, 12L, NOW)).as(status.name()).contains(ErrorCode.POST_NOT_OPEN);
        }
    }

    @Test
    void 마감_시간_정각부터_DEADLINE_PASSED이고_1초_전까지는_신청할_수_있다() {
        Post post = post();
        assertThat(JoinCheck.blockedBy(post, 12L, START.minusSeconds(1))).isEmpty();
        assertThat(JoinCheck.blockedBy(post, 12L, START)).contains(ErrorCode.DEADLINE_PASSED);
        assertThat(JoinCheck.blockedBy(post, 12L, START.plusSeconds(1))).contains(ErrorCode.DEADLINE_PASSED);
    }

    @Test
    void 정원이_찼으면_CAPACITY_FULL() {
        Post post = post();
        ReflectionTestUtils.setField(post, "confirmedCount", 6);
        assertThat(JoinCheck.blockedBy(post, 12L, NOW)).contains(ErrorCode.CAPACITY_FULL);
    }

    @Test
    void 이유가_여러_개면_PRD_순서로_모집_상태_마감_내_글_정원_순이다() {
        Post post = post();
        ReflectionTestUtils.setField(post, "confirmedCount", 6);

        // 내 글 + 정원 참 -> 내 글이 먼저
        assertThat(JoinCheck.blockedBy(post, AUTHOR, NOW)).contains(ErrorCode.OWN_POST);
        // 마감 + 내 글 -> 마감이 먼저
        assertThat(JoinCheck.blockedBy(post, AUTHOR, START)).contains(ErrorCode.DEADLINE_PASSED);
        // 모집 중 아님 + 마감 -> 모집 중 아님이 먼저
        ReflectionTestUtils.setField(post, "status", PostStatus.CANCELLED);
        assertThat(JoinCheck.blockedBy(post, AUTHOR, START)).contains(ErrorCode.POST_NOT_OPEN);
    }
}
