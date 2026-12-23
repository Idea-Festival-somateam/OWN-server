package com.example.own.recommendation.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.own.global.config.ClockConfig;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostConditions;
import com.example.own.support.GwangjuRegions;
import com.example.own.user.domain.Level;
import com.example.own.user.domain.PreferredTime;
import com.example.own.user.domain.Sport;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import org.junit.jupiter.api.Test;

/** PRD BR-23의 점수 규칙. */
class RecommendationScoreTest {

    private static Post post(DayOfWeek day, int hour, PostConditions conditions) {
        Instant start = ZonedDateTime.now(ClockConfig.SEOUL).plusDays(10).with(TemporalAdjusters.nextOrSame(day))
                .withHour(hour).withMinute(0).withSecond(0).withNano(0).toInstant();
        return Post.create(1L, "제목", Sport.BADMINTON, null, GwangjuRegions.BUK_GU, "장소", start,
                start.plus(Duration.ofHours(2)), null, 6, conditions, List.of(), "설명", Instant.now());
    }

    @Test
    void 평일_저녁만_고른_사람에게_주말_저녁_모임은_시간대만_맞는다() {
        RecommendationScore score = RecommendationScore.of(post(DayOfWeek.SATURDAY, 19, PostConditions.NONE),
                Level.BEGINNER, List.of(PreferredTime.WEEKDAY_EVENING));

        assertThat(score).isEqualTo(new RecommendationScore(true, false, true));
        assertThat(score.score()).isEqualTo(2);
    }

    @Test
    void 선호_시간_조합은_나눠서_센다_평일_아침과_주말_저녁을_고르면_평일_저녁도_둘_다_맞는다() {
        RecommendationScore score = RecommendationScore.of(post(DayOfWeek.WEDNESDAY, 19, PostConditions.NONE),
                Level.BEGINNER, List.of(PreferredTime.WEEKDAY_MORNING, PreferredTime.WEEKEND_EVENING));

        assertThat(score).isEqualTo(new RecommendationScore(true, true, true));
        assertThat(score.score()).isEqualTo(3);
    }

    @Test
    void 선호_시간이_없으면_평일_주말과_시간대는_맞지_않는다() {
        RecommendationScore score = RecommendationScore.of(post(DayOfWeek.SUNDAY, 10, PostConditions.NONE),
                Level.BEGINNER, List.of());

        assertThat(score).isEqualTo(new RecommendationScore(true, false, false));
    }

    @Test
    void 수준_조건이_없는_글은_수준이_맞은_것으로_센다() {
        assertThat(RecommendationScore.of(post(DayOfWeek.MONDAY, 10, PostConditions.NONE), null, List.of()).level())
                .isTrue();
    }

    @Test
    void 수준_조건이_있으면_범위_안일_때만_맞는다() {
        PostConditions conditions = new PostConditions(Level.BEGINNER, Level.INTERMEDIATE, null, null, null, null);

        assertThat(RecommendationScore.levelMatches(conditions, Level.ENTRY)).isFalse();
        assertThat(RecommendationScore.levelMatches(conditions, Level.BEGINNER)).isTrue();
        assertThat(RecommendationScore.levelMatches(conditions, Level.INTERMEDIATE)).isTrue();
        assertThat(RecommendationScore.levelMatches(conditions, Level.ADVANCED)).isFalse();
        assertThat(RecommendationScore.levelMatches(conditions, null)).isFalse();
    }

    @Test
    void 최소만_있거나_최대만_있는_조건도_본다() {
        assertThat(RecommendationScore.levelMatches(
                new PostConditions(Level.INTERMEDIATE, null, null, null, null, null), Level.BEGINNER)).isFalse();
        assertThat(RecommendationScore.levelMatches(
                new PostConditions(null, Level.BEGINNER, null, null, null, null), Level.ADVANCED)).isFalse();
        assertThat(RecommendationScore.levelMatches(
                new PostConditions(null, Level.BEGINNER, null, null, null, null), Level.ENTRY)).isTrue();
    }

    @Test
    void 시간대_경계는_한국_시간_기준이다() {
        // 22시는 밤, 21시는 저녁, 새벽 5시는 밤, 6시는 아침
        assertThat(RecommendationScore.of(post(DayOfWeek.MONDAY, 22, PostConditions.NONE), null,
                List.of(PreferredTime.WEEKDAY_NIGHT)).timeSlot()).isTrue();
        assertThat(RecommendationScore.of(post(DayOfWeek.MONDAY, 21, PostConditions.NONE), null,
                List.of(PreferredTime.WEEKDAY_NIGHT)).timeSlot()).isFalse();
        assertThat(RecommendationScore.of(post(DayOfWeek.MONDAY, 5, PostConditions.NONE), null,
                List.of(PreferredTime.WEEKDAY_NIGHT)).timeSlot()).isTrue();
        assertThat(RecommendationScore.of(post(DayOfWeek.MONDAY, 6, PostConditions.NONE), null,
                List.of(PreferredTime.WEEKDAY_MORNING)).timeSlot()).isTrue();
    }
}
