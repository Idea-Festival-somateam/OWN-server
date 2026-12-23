package com.example.own.post.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.own.global.error.ErrorCode;
import com.example.own.global.error.ErrorResponse.Detail;
import com.example.own.support.GwangjuRegions;
import com.example.own.user.domain.Gender;
import com.example.own.user.domain.Level;
import com.example.own.user.domain.Sport;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Set;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** 참가 신청이 막히는 이유와 그 순서 (PRD BR-09, BR-02). */
class JoinCheckTest {

    static final Instant NOW = Instant.parse("2026-12-10T00:00:00Z");
    /** 서울 시간으로 2026-12-11 09:00 (모임 날짜는 2026-12-11) */
    static final Instant START = Instant.parse("2026-12-11T00:00:00Z");
    static final long AUTHOR = 7;

    private Post post(PostConditions conditions) {
        return Post.create(AUTHOR, "제목", Sport.BADMINTON, null, GwangjuRegions.BUK_GU, "장소", START, START.plusSeconds(7200),
                null, 6, conditions, List.of(), "설명", NOW);
    }

    private Post post() {
        return post(PostConditions.NONE);
    }

    private static JoinApplicant applicant(long userId) {
        return new JoinApplicant(userId, Gender.FEMALE, LocalDate.of(2000, 1, 1), null, null, null, false, Set.of(), Set.of());
    }

    /** 작성자와 차단 관계인 회원 */
    private static JoinApplicant blockedApplicant() {
        return new JoinApplicant(12, Gender.FEMALE, LocalDate.of(2000, 1, 1), null, null, null, true, Set.of(), Set.of());
    }

    private static JoinApplicant applicant(Gender gender, LocalDate birthDate, Level level) {
        return new JoinApplicant(12, gender, birthDate, level, null, null, false, Set.of(), Set.of());
    }

    private static Optional<ErrorCode> code(Optional<JoinBlock> block) {
        return block.map(JoinBlock::code);
    }

    // --- 모집글 자체로 정해지는 것 ---

    @Test
    void 모집_중이고_마감_전이고_남이면_신청할_수_있다() {
        assertThat(JoinCheck.blockedBy(post(), applicant(12), NOW)).isEmpty();
    }

    @Test
    void 로그인하지_않은_사람도_모집글_자체로는_신청할_수_있다고_본다() {
        assertThat(JoinCheck.blockedBy(post(), null, NOW)).isEmpty();
    }

    @Test
    void 내_글이면_OWN_POST() {
        assertThat(code(JoinCheck.blockedBy(post(), applicant(AUTHOR), NOW))).contains(ErrorCode.OWN_POST);
    }

    @Test
    void 모집_중이_아니면_POST_NOT_OPEN() {
        for (PostStatus status : new PostStatus[] {PostStatus.CLOSED, PostStatus.CANCELLED, PostStatus.ENDED}) {
            Post post = post();
            ReflectionTestUtils.setField(post, "status", status);
            assertThat(code(JoinCheck.blockedBy(post, applicant(12), NOW))).as(status.name()).contains(ErrorCode.POST_NOT_OPEN);
        }
    }

    @Test
    void 종료_시간이_지났으면_자동_종료_전이라도_POST_NOT_OPEN() {
        assertThat(code(JoinCheck.blockedBy(post(), applicant(12), START.plusSeconds(7200)))).contains(ErrorCode.POST_NOT_OPEN);
    }

    @Test
    void 마감_시간_정각부터_DEADLINE_PASSED이고_1초_전까지는_신청할_수_있다() {
        Post post = post();
        assertThat(JoinCheck.blockedBy(post, applicant(12), START.minusSeconds(1))).isEmpty();
        assertThat(code(JoinCheck.blockedBy(post, applicant(12), START))).contains(ErrorCode.DEADLINE_PASSED);
        assertThat(code(JoinCheck.blockedBy(post, applicant(12), START.plusSeconds(1)))).contains(ErrorCode.DEADLINE_PASSED);
    }

    @Test
    void 정원이_찼으면_CAPACITY_FULL() {
        Post post = post();
        ReflectionTestUtils.setField(post, "confirmedCount", 6);
        assertThat(code(JoinCheck.blockedBy(post, applicant(12), NOW))).contains(ErrorCode.CAPACITY_FULL);
    }

    @Test
    void 이유가_여러_개면_PRD_순서로_모집_상태_마감_내_글_조건_정원_순이다() {
        Post post = post(new PostConditions(null, null, Gender.MALE, null, null, null));
        ReflectionTestUtils.setField(post, "confirmedCount", 6);

        // 조건 미충족 + 정원 참 -> 조건이 먼저
        assertThat(code(JoinCheck.blockedBy(post, applicant(12), NOW))).contains(ErrorCode.CONDITION_NOT_MET);
        // 내 글 + 조건 미충족 -> 내 글이 먼저
        assertThat(code(JoinCheck.blockedBy(post, applicant(AUTHOR), NOW))).contains(ErrorCode.OWN_POST);
        // 마감 + 내 글 -> 마감이 먼저
        assertThat(code(JoinCheck.blockedBy(post, applicant(AUTHOR), START))).contains(ErrorCode.DEADLINE_PASSED);
        // 모집 중 아님 + 마감 -> 모집 중 아님이 먼저
        ReflectionTestUtils.setField(post, "status", PostStatus.CANCELLED);
        assertThat(code(JoinCheck.blockedBy(post, applicant(AUTHOR), START))).contains(ErrorCode.POST_NOT_OPEN);
    }

    // --- 차단 (BR-25) ---

    @Test
    void 작성자와_차단_관계면_BLOCKED_USER() {
        assertThat(code(JoinCheck.blockedBy(post(), blockedApplicant(), NOW))).contains(ErrorCode.BLOCKED_USER);
    }

    @Test
    void 차단은_마지막에_본다_다른_이유가_있으면_그_이유가_먼저다() {
        // 정원 참 + 차단 -> 정원이 먼저
        Post full = post();
        ReflectionTestUtils.setField(full, "confirmedCount", 6);
        assertThat(code(JoinCheck.blockedBy(full, blockedApplicant(), NOW))).contains(ErrorCode.CAPACITY_FULL);
        // 조건 미충족 + 차단 -> 조건이 먼저
        Post menOnly = post(new PostConditions(null, null, Gender.MALE, null, null, null));
        assertThat(code(JoinCheck.blockedBy(menOnly, blockedApplicant(), NOW))).contains(ErrorCode.CONDITION_NOT_MET);
        // 마감 + 차단 -> 마감이 먼저
        assertThat(code(JoinCheck.blockedBy(post(), blockedApplicant(), START))).contains(ErrorCode.DEADLINE_PASSED);
        // 수준을 정하지 않음 + 차단 -> 수준이 먼저
        Post leveled = post(new PostConditions(Level.BEGINNER, null, null, null, null, null));
        assertThat(code(JoinCheck.blockedBy(leveled, blockedApplicant(), NOW))).contains(ErrorCode.LEVEL_NOT_SET);
        // 모집 중 아님 + 차단 -> 모집 중 아님이 먼저
        Post cancelled = post();
        ReflectionTestUtils.setField(cancelled, "status", PostStatus.CANCELLED);
        assertThat(code(JoinCheck.blockedBy(cancelled, blockedApplicant(), NOW))).contains(ErrorCode.POST_NOT_OPEN);
    }

    // --- 참가 조건 (BR-02) ---

    @Test
    void 수준_조건이_없으면_수준을_정하지_않았어도_신청할_수_있다() {
        assertThat(JoinCheck.blockedBy(post(), applicant(Gender.MALE, LocalDate.of(2000, 1, 1), null), NOW)).isEmpty();
    }

    @Test
    void 수준_조건이_있는데_그_종목_수준을_정하지_않았으면_LEVEL_NOT_SET() {
        Post post = post(new PostConditions(Level.ENTRY, Level.BEGINNER, null, null, null, null));
        assertThat(code(JoinCheck.blockedBy(post, applicant(Gender.MALE, LocalDate.of(2000, 1, 1), null), NOW)))
                .contains(ErrorCode.LEVEL_NOT_SET);
    }

    @Test
    void 수준_조건은_최소와_최대_사이면_통과하고_경계도_포함한다() {
        Post post = post(new PostConditions(Level.BEGINNER, Level.INTERMEDIATE, null, null, null, null));
        for (Level level : new Level[] {Level.BEGINNER, Level.INTERMEDIATE}) {
            assertThat(JoinCheck.blockedBy(post, applicant(Gender.MALE, LocalDate.of(2000, 1, 1), level), NOW))
                    .as(level.name()).isEmpty();
        }
    }

    @Test
    void 수준이_범위_밖이면_CONDITION_NOT_MET_level() {
        Post post = post(new PostConditions(Level.BEGINNER, Level.INTERMEDIATE, null, null, null, null));
        for (Level level : new Level[] {Level.ENTRY, Level.ADVANCED}) {
            Optional<JoinBlock> block = JoinCheck.blockedBy(post, applicant(Gender.MALE, LocalDate.of(2000, 1, 1), level), NOW);
            assertThat(code(block)).as(level.name()).contains(ErrorCode.CONDITION_NOT_MET);
            assertThat(block.get().details()).singleElement().satisfies(d -> {
                assertThat(d.field()).isEqualTo("level");
                assertThat(d.reason()).isEqualTo("OUT_OF_RANGE");
            });
        }
    }

    @Test
    void 수준은_한쪽만_걸려_있어도_검사한다() {
        Post onlyMin = post(new PostConditions(Level.INTERMEDIATE, null, null, null, null, null));
        assertThat(code(JoinCheck.blockedBy(onlyMin, applicant(Gender.MALE, LocalDate.of(2000, 1, 1), Level.BEGINNER), NOW)))
                .contains(ErrorCode.CONDITION_NOT_MET);
        assertThat(JoinCheck.blockedBy(onlyMin, applicant(Gender.MALE, LocalDate.of(2000, 1, 1), Level.ADVANCED), NOW)).isEmpty();

        Post onlyMax = post(new PostConditions(null, Level.BEGINNER, null, null, null, null));
        assertThat(code(JoinCheck.blockedBy(onlyMax, applicant(Gender.MALE, LocalDate.of(2000, 1, 1), Level.INTERMEDIATE), NOW)))
                .contains(ErrorCode.CONDITION_NOT_MET);
    }

    @Test
    void 성별이_다르면_CONDITION_NOT_MET_gender() {
        Post post = post(new PostConditions(null, null, Gender.FEMALE, null, null, null));

        assertThat(JoinCheck.blockedBy(post, applicant(Gender.FEMALE, LocalDate.of(2000, 1, 1), null), NOW)).isEmpty();
        Optional<JoinBlock> block = JoinCheck.blockedBy(post, applicant(Gender.MALE, LocalDate.of(2000, 1, 1), null), NOW);
        assertThat(code(block)).contains(ErrorCode.CONDITION_NOT_MET);
        assertThat(block.get().details()).singleElement().extracting("field").isEqualTo("gender");
    }

    @Test
    void 나이는_모임_날짜_기준_만_나이로_경계를_포함해_검사한다() {
        // 모임 날짜는 2026-12-11 (한국 시간). 2000-12-11생은 그날 만 26세가 된다
        Post post = post(new PostConditions(null, null, null, 20, 26, null));

        assertThat(JoinCheck.blockedBy(post, applicant(Gender.MALE, LocalDate.of(2000, 12, 11), null), NOW)).isEmpty();
        // 하루 늦은 2000-12-12생은 모임 날에 아직 만 25세 -> 통과 (20~26)
        assertThat(JoinCheck.blockedBy(post, applicant(Gender.MALE, LocalDate.of(2000, 12, 12), null), NOW)).isEmpty();
        // 1999-12-11생은 모임 날에 만 27세 -> 범위 밖
        Optional<JoinBlock> tooOld = JoinCheck.blockedBy(post, applicant(Gender.MALE, LocalDate.of(1999, 12, 11), null), NOW);
        assertThat(code(tooOld)).contains(ErrorCode.CONDITION_NOT_MET);
        assertThat(tooOld.get().details()).singleElement().extracting("field").isEqualTo("age");
        // 2006-12-12생은 모임 날에 만 19세(생일 하루 전) -> 범위 밖. 2006-12-11생은 만 20세 -> 통과
        assertThat(code(JoinCheck.blockedBy(post, applicant(Gender.MALE, LocalDate.of(2006, 12, 12), null), NOW)))
                .contains(ErrorCode.CONDITION_NOT_MET);
        assertThat(JoinCheck.blockedBy(post, applicant(Gender.MALE, LocalDate.of(2006, 12, 11), null), NOW)).isEmpty();
    }

    @Test
    void 성별과_생년월일을_모르면_그_조건이_있는_글에는_참가할_수_없고_없는_글에는_참가할_수_있다() {
        JoinApplicant unknown = applicant(null, null, null);

        assertThat(JoinCheck.blockedBy(post(new PostConditions(null, null, null, null, null, null)), unknown, NOW)).isEmpty();
        Optional<JoinBlock> byGender = JoinCheck.blockedBy(post(new PostConditions(null, null, Gender.FEMALE, null, null, null)), unknown, NOW);
        assertThat(code(byGender)).contains(ErrorCode.CONDITION_NOT_MET);
        assertThat(byGender.get().details()).singleElement().extracting("field").isEqualTo("gender");
        Optional<JoinBlock> byAge = JoinCheck.blockedBy(post(new PostConditions(null, null, null, 20, 26, null)), unknown, NOW);
        assertThat(code(byAge)).contains(ErrorCode.CONDITION_NOT_MET);
        assertThat(byAge.get().details()).singleElement().extracting("field").isEqualTo("age");
    }

    @Test
    void 나이는_한쪽만_걸려_있어도_검사한다() {
        Post onlyMin = post(new PostConditions(null, null, null, 30, null, null));
        assertThat(code(JoinCheck.blockedBy(onlyMin, applicant(Gender.MALE, LocalDate.of(2000, 1, 1), null), NOW)))
                .contains(ErrorCode.CONDITION_NOT_MET);
        assertThat(JoinCheck.blockedBy(onlyMin, applicant(Gender.MALE, LocalDate.of(1990, 1, 1), null), NOW)).isEmpty();
    }

    @Test
    void 조건_검사_순서는_수준_성별_나이다() {
        Post post = post(new PostConditions(Level.ENTRY, Level.ENTRY, Gender.MALE, 40, null, null));
        JoinApplicant youngWoman = applicant(Gender.FEMALE, LocalDate.of(2000, 1, 1), Level.ADVANCED);

        // 수준, 성별, 나이가 모두 어긋나면 수준이 먼저
        assertThat(JoinCheck.blockedBy(post, youngWoman, NOW).get().details()).singleElement().extracting("field").isEqualTo("level");
        // 수준이 맞으면 성별이 먼저
        JoinApplicant rightLevel = applicant(Gender.FEMALE, LocalDate.of(2000, 1, 1), Level.ENTRY);
        assertThat(JoinCheck.blockedBy(post, rightLevel, NOW).get().details()).singleElement().extracting("field").isEqualTo("gender");
    }

    @Test
    void 로그인하지_않은_사람은_조건을_검사하지_않는다() {
        Post post = post(new PostConditions(Level.ADVANCED, null, Gender.MALE, 40, null, null));

        assertThat(JoinCheck.blockedBy(post, null, NOW)).isEmpty();
    }

    @Test
    void 정한_시간_차이가_있어도_글_조건은_그대로다() {
        // 서울 날짜 경계: 2026-12-10 23:00 UTC는 서울 12-11 08:00
        Instant start = Instant.parse("2026-12-10T23:00:00Z");
        Post post = Post.create(AUTHOR, "제목", Sport.BADMINTON, null, GwangjuRegions.BUK_GU, "장소", start, start.plus(Duration.ofHours(2)),
                null, 6, new PostConditions(null, null, null, null, 25, null), List.of(), "설명", NOW);

        // 모임 날짜는 한국 시간 2026-12-11이다. 2000-12-11생은 그날 만 26세라 25세 이하 조건에 어긋난다
        assertThat(code(JoinCheck.blockedBy(post, applicant(Gender.MALE, LocalDate.of(2000, 12, 11), null), NOW)))
                .contains(ErrorCode.CONDITION_NOT_MET);
        // 2000-12-12생은 모임 날에 만 25세라 통과한다 (UTC 날짜 12-10을 쓰면 틀리게 계산되는 경계)
        assertThat(JoinCheck.blockedBy(post, applicant(Gender.MALE, LocalDate.of(2000, 12, 12), null), NOW)).isEmpty();
    }

    @Test
    void 출석률이_조건보다_낮으면_막고_같거나_아직_없으면_통과한다() {
        Post post = post(new PostConditions(null, null, null, null, null, 70));

        JoinBlock block = JoinCheck.blockedBy(post, withRate(69), NOW).orElseThrow();
        assertThat(block.code()).isEqualTo(ErrorCode.CONDITION_NOT_MET);
        assertThat(block.details()).containsExactly(new Detail("attendanceRate", "OUT_OF_RANGE"));
        assertThat(JoinCheck.blockedBy(post, withRate(70), NOW)).isEmpty();
        assertThat(JoinCheck.blockedBy(post, withRate(null), NOW)).isEmpty();
        assertThat(JoinCheck.blockedBy(post(PostConditions.NONE), withRate(0), NOW)).isEmpty();
    }

    @Test
    void 나이가_먼저_어긋나면_출석률보다_나이를_알려_준다() {
        Post post = post(new PostConditions(null, null, null, 40, null, 90));

        assertThat(JoinCheck.blockedBy(post, withRate(0), NOW).orElseThrow().details())
                .containsExactly(new Detail("age", "OUT_OF_RANGE"));
    }

    @Test
    void 기준이_OWN_등급이면_등급으로_비교한다_PRD_v2_BR_106() {
        PostConditions conditions = new PostConditions(Level.INTERMEDIATE, null, null, null, null,
                LevelBasis.OWN_LEVEL, null);

        assertThat(JoinCheck.blockedBy(post(conditions), leveled(Level.BEGINNER, Level.INTERMEDIATE), NOW)).isEmpty();
        assertThat(code(JoinCheck.blockedBy(post(conditions), leveled(Level.ADVANCED, Level.BEGINNER), NOW)))
                .contains(ErrorCode.CONDITION_NOT_MET);
        // 등급이 있어도 본인 수준을 정하지 않았으면 먼저 입력받는다
        assertThat(code(JoinCheck.blockedBy(post(conditions), leveled(null, Level.ADVANCED), NOW)))
                .contains(ErrorCode.LEVEL_NOT_SET);
    }

    @Test
    void 기준이_본인_수준이면_OWN_등급은_보지_않는다() {
        PostConditions conditions = new PostConditions(Level.INTERMEDIATE, null, null, null, null, null);

        assertThat(code(JoinCheck.blockedBy(post(conditions), leveled(Level.BEGINNER, Level.ADVANCED), NOW)))
                .contains(ErrorCode.CONDITION_NOT_MET);
    }

    private static JoinApplicant leveled(Level self, Level own) {
        return new JoinApplicant(12, Gender.FEMALE, LocalDate.of(2000, 1, 1), self, own, null, false,
                Set.of(), Set.of());
    }

    private static JoinApplicant withRate(Integer rate) {
        return new JoinApplicant(12, Gender.FEMALE, LocalDate.of(2000, 1, 1), null, null, rate, false, Set.of(), Set.of());
    }
}
