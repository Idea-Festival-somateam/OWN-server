package com.example.own.video.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.own.user.domain.Level;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** 점수와 등급 (PRD v2 BR-98, BR-111). */
class ScoreAverageTest {

    /** 동작 5개(항목 20개)면 평균이 딱 1.8, 2.6, 3.3이 될 수 있다 */
    @ParameterizedTest
    @CsvSource({"35, 20, ENTRY", "36, 20, BEGINNER", "51, 20, BEGINNER", "52, 20, INTERMEDIATE",
            "65, 20, INTERMEDIATE", "66, 20, ADVANCED", "4, 4, ENTRY", "16, 4, ADVANCED"})
    void 경계에_닿으면_위_등급이다(int sum, int count, Level level) {
        assertThat(new ScoreAverage(sum, count).level()).isEqualTo(level);
    }

    @Test
    void 종목_평균은_동작_평균의_평균이고_보여_줄_때만_반올림한다() {
        // 기준표 1.3의 예: 점프슛 2.75, 레이업 2.0이면 2.375라 초급
        ScoreAverage average = ScoreAverage.of(List.of(new VideoScores(3, 3, 2, 3), new VideoScores(2, 2, 2, 2)));

        assertThat(average.rounded()).isEqualTo(2.38);
        assertThat(average.level()).isEqualTo(Level.BEGINNER);
    }

    @Test
    void 반올림하면_경계인_평균도_반올림_전_값으로_등급을_정한다() {
        // 1.796은 1.80으로 보이지만 입문이다
        ScoreAverage average = new ScoreAverage(449, 250);

        assertThat(average.rounded()).isEqualTo(1.8);
        assertThat(average.level()).isEqualTo(Level.ENTRY);
    }

    @Test
    void 점수는_1점부터_4점이다() {
        assertThatThrownBy(() -> new VideoScores(0, 1, 1, 1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new VideoScores(1, 1, 1, 5)).isInstanceOf(IllegalArgumentException.class);
    }
}
