package com.example.own.post.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.user.domain.Gender;
import com.example.own.user.domain.Level;
import com.example.own.user.domain.Sport;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** 모집글 작성 규칙 (PRD BR-01~04, BR-18). 경계 값을 고정한 시간으로 확인한다. */
class PostPolicyTest {

    static final Instant NOW = Instant.parse("2026-12-10T00:00:00Z");
    static final Instant START = NOW.plus(Duration.ofDays(3));
    static final Instant END = START.plus(Duration.ofHours(2));

    private static BusinessException schedule(Instant start, Instant end, Instant deadline) {
        return (BusinessException) org.assertj.core.api.Assertions.catchThrowable(
                () -> PostPolicy.validateSchedule(NOW, start, end, deadline));
    }

    private static void assertSchedule(Instant start, Instant end, Instant deadline, String field, String reason) {
        BusinessException e = schedule(start, end, deadline);
        assertThat(e).isNotNull();
        assertThat(e.errorCode()).isEqualTo(ErrorCode.INVALID_SCHEDULE);
        assertThat(e.details()).singleElement().satisfies(d -> {
            assertThat(d.field()).isEqualTo(field);
            assertThat(d.reason()).isEqualTo(reason);
        });
    }

    @Test
    void 정상_일정은_통과한다() {
        assertThatCode(() -> PostPolicy.validateSchedule(NOW, START, END, null)).doesNotThrowAnyException();
        assertThatCode(() -> PostPolicy.validateSchedule(NOW, START, END, START.minusSeconds(3600)))
                .doesNotThrowAnyException();
    }

    @Test
    void 시작_시간이_지금이거나_과거면_START_IN_PAST() {
        assertSchedule(NOW, NOW.plusSeconds(3600), null, "startAt", "START_IN_PAST");
        assertSchedule(NOW.minusSeconds(1), NOW.plusSeconds(3600), null, "startAt", "START_IN_PAST");
    }

    @Test
    void 시작_시간이_지금_바로_다음이면_통과한다() {
        assertThatCode(() -> PostPolicy.validateSchedule(NOW, NOW.plusSeconds(1), NOW.plusSeconds(2), null))
                .doesNotThrowAnyException();
    }

    @Test
    void 시작_시간이_정확히_30일_뒤면_통과하고_1초_넘으면_START_TOO_FAR() {
        Instant limit = NOW.plus(Duration.ofDays(30));
        assertThatCode(() -> PostPolicy.validateSchedule(NOW, limit, limit.plusSeconds(60), null))
                .doesNotThrowAnyException();
        assertSchedule(limit.plusSeconds(1), limit.plusSeconds(60), null, "startAt", "START_TOO_FAR");
    }

    @Test
    void 종료_시간이_시작과_같거나_빠르면_END_BEFORE_START() {
        assertSchedule(START, START, null, "endAt", "END_BEFORE_START");
        assertSchedule(START, START.minusSeconds(1), null, "endAt", "END_BEFORE_START");
    }

    @Test
    void 마감_시간이_시작보다_뒤면_DEADLINE_AFTER_START() {
        assertSchedule(START, END, START.plusSeconds(1), "deadlineAt", "DEADLINE_AFTER_START");
    }

    @Test
    void 마감_시간이_시작과_같으면_통과한다() {
        assertThatCode(() -> PostPolicy.validateSchedule(NOW, START, END, START)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(ints = {2, 3, 49, 50})
    void 정원_2에서_50은_통과한다(int capacity) {
        assertThatCode(() -> PostPolicy.validateCapacity(capacity)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(ints = {Integer.MIN_VALUE, -1, 0, 1, 51, Integer.MAX_VALUE})
    void 정원이_2에서_50_밖이면_INVALID_CAPACITY(int capacity) {
        assertThatThrownBy(() -> PostPolicy.validateCapacity(capacity))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.INVALID_CAPACITY));
    }

    @Test
    void 조건이_없거나_한쪽만_있어도_통과한다() {
        assertThatCode(() -> PostPolicy.validateConditions(PostConditions.NONE, Sport.BADMINTON)).doesNotThrowAnyException();
        assertThatCode(() -> PostPolicy.validateConditions(new PostConditions(Level.BEGINNER, null, null, null, null, null), Sport.BADMINTON))
                .doesNotThrowAnyException();
        assertThatCode(() -> PostPolicy.validateConditions(new PostConditions(null, null, Gender.FEMALE, 20, null, null), Sport.BADMINTON))
                .doesNotThrowAnyException();
        assertThatCode(() -> PostPolicy.validateConditions(new PostConditions(Level.BEGINNER, Level.BEGINNER, null, 20, 20, null), Sport.BADMINTON))
                .doesNotThrowAnyException();
    }

    @Test
    void 수준_최소가_최대보다_높으면_INVALID_CONDITION() {
        assertThatThrownBy(() -> PostPolicy.validateConditions(
                new PostConditions(Level.INTERMEDIATE, Level.BEGINNER, null, null, null, null), Sport.BADMINTON))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.INVALID_CONDITION));
    }

    @Test
    void 나이_최소가_최대보다_크면_INVALID_CONDITION() {
        assertThatThrownBy(() -> PostPolicy.validateConditions(new PostConditions(null, null, null, 30, 20, null), Sport.BADMINTON))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.INVALID_CONDITION));
    }

    @Test
    void 나이가_음수면_INVALID_CONDITION() {
        assertThatThrownBy(() -> PostPolicy.validateConditions(new PostConditions(null, null, null, -1, null, null), Sport.BADMINTON))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.INVALID_CONDITION));
    }

    @Test
    void 사진은_3장까지_통과하고_4장부터_TOO_MANY_IMAGES() {
        assertThatCode(() -> PostPolicy.validateImages(List.of("p/1", "p/2", "p/3"), "p/")).doesNotThrowAnyException();
        assertThatThrownBy(() -> PostPolicy.validateImages(List.of("p/1", "p/2", "p/3", "p/4"), "p/"))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.TOO_MANY_IMAGES));
    }

    @Test
    void 우리_버킷이_아닌_사진_주소는_거부한다() {
        assertThatThrownBy(() -> PostPolicy.validateImages(List.of("https://evil.example/x.jpg"), "p/"))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.INVALID_REQUEST));
        assertThatThrownBy(() -> PostPolicy.validateImages(List.of("p/1"), null))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void 종목이_기타면_sportOther가_2에서_20자여야_한다() {
        assertThat(PostPolicy.validateSportOther(Sport.OTHER, "펜싱")).isEqualTo("펜싱");
        assertThat(PostPolicy.validateSportOther(Sport.OTHER, " ".repeat(2) + "a".repeat(20) + " ")).hasSize(20);
        for (String bad : new String[] {null, "", " ", "가", " 가 ", "a".repeat(21)}) {
            assertThatThrownBy(() -> PostPolicy.validateSportOther(Sport.OTHER, bad))
                    .as("sportOther=%s", bad)
                    .isInstanceOfSatisfying(BusinessException.class, e -> {
                        assertThat(e.errorCode()).isEqualTo(ErrorCode.INVALID_REQUEST);
                        assertThat(e.details()).singleElement().extracting("field").isEqualTo("sportOther");
                    });
        }
    }

    @Test
    void 종목이_기타가_아니면_sportOther는_무시하고_null로_저장한다() {
        assertThat(PostPolicy.validateSportOther(Sport.BADMINTON, "펜싱")).isNull();
        assertThat(PostPolicy.validateSportOther(Sport.BADMINTON, null)).isNull();
    }

    @Test
    void 출석률_조건은_50_70_90만_된다() {
        for (int rate : new int[] {50, 70, 90}) {
            assertThatCode(() -> PostPolicy.validateConditions(new PostConditions(null, null, null, null, null, rate), Sport.BADMINTON))
                    .doesNotThrowAnyException();
        }
        for (int rate : new int[] {-50, 0, 49, 60, 100}) {
            assertThatThrownBy(() -> PostPolicy.validateConditions(new PostConditions(null, null, null, null, null, rate), Sport.BADMINTON))
                    .isInstanceOfSatisfying(BusinessException.class,
                            e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.INVALID_CONDITION));
        }
    }
}
