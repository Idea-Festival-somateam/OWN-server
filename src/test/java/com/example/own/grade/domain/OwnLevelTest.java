package com.example.own.grade.domain;

import static com.example.own.grade.domain.GameOutcome.HIGHER;
import static com.example.own.grade.domain.GameOutcome.LOWER;
import static com.example.own.grade.domain.GameOutcome.SAME;
import static org.assertj.core.api.Assertions.assertThat;

import com.example.own.user.domain.Level;
import com.example.own.user.domain.Sport;
import org.junit.jupiter.api.Test;

/** PRD v2 BR-104, BR-105 */
class OwnLevelTest {

    @Test
    void 가장_많이_받은_평가가_결과이고_동수면_맞음이다() {
        assertThat(GameOutcome.of(2, 1, 0)).isEqualTo(HIGHER);
        assertThat(GameOutcome.of(0, 1, 2)).isEqualTo(LOWER);
        assertThat(GameOutcome.of(1, 2, 1)).isEqualTo(SAME);
        assertThat(GameOutcome.of(1, 0, 1)).isEqualTo(SAME);
        assertThat(GameOutcome.of(2, 2, 0)).isEqualTo(SAME);
    }

    @Test
    void 다섯_경기가_쌓여야_움직인다() {
        OwnLevel level = level(Level.BEGINNER);

        for (int i = 0; i < 4; i++) {
            assertThat(level.apply(HIGHER)).isFalse();
        }
        assertThat(level.apply(SAME)).isTrue();
        assertThat(level.getLevel()).isEqualTo(Level.INTERMEDIATE);
    }

    @Test
    void 낮음이_세_번이면_내려가고_두_번이면_그대로다() {
        OwnLevel level = level(Level.BEGINNER);
        apply(level, LOWER, LOWER, SAME, SAME, SAME);
        assertThat(level.getLevel()).isEqualTo(Level.BEGINNER);

        // 최근 5경기만 본다. 처음의 낮음 둘은 밀려난다
        apply(level, SAME, SAME, LOWER, LOWER);
        assertThat(level.getLevel()).isEqualTo(Level.BEGINNER);
        apply(level, LOWER);
        assertThat(level.getLevel()).isEqualTo(Level.ENTRY);
    }

    @Test
    void 바뀌면_다시_다섯_경기를_모은다() {
        OwnLevel level = level(Level.ENTRY);
        apply(level, HIGHER, HIGHER, HIGHER, HIGHER, HIGHER);
        assertThat(level.getLevel()).isEqualTo(Level.BEGINNER);

        apply(level, HIGHER, HIGHER, HIGHER, HIGHER);
        assertThat(level.getLevel()).isEqualTo(Level.BEGINNER);
        apply(level, HIGHER);
        assertThat(level.getLevel()).isEqualTo(Level.INTERMEDIATE);
    }

    @Test
    void 고급_위와_입문_아래로는_움직이지_않는다() {
        OwnLevel top = level(Level.ADVANCED);
        OwnLevel bottom = level(Level.ENTRY);
        for (int i = 0; i < 12; i++) {
            assertThat(top.apply(HIGHER)).isFalse();
            assertThat(bottom.apply(LOWER)).isFalse();
        }
        assertThat(top.getLevel()).isEqualTo(Level.ADVANCED);
        assertThat(bottom.getLevel()).isEqualTo(Level.ENTRY);
    }

    private static OwnLevel level(Level start) {
        return new OwnLevel(1, Sport.BADMINTON, start);
    }

    private static void apply(OwnLevel level, GameOutcome... outcomes) {
        for (GameOutcome outcome : outcomes) {
            level.apply(outcome);
        }
    }
}
