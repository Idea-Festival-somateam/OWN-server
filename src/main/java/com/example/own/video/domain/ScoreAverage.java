package com.example.own.video.domain;

import com.example.own.user.domain.Level;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;

/**
 * 항목 점수의 평균 (PRD v2 BR-98, BR-111). 등급은 반올림하지 않은 평균으로 정한다. 1.8 같은 경계가 소수 오차로 밀리지 않게
 * 합과 개수로 비교한다. 동작마다 항목이 4개로 같아서, 동작 평균의 평균은 모든 항목 점수의 평균과 같다.
 */
public record ScoreAverage(int sum, int count) {

    public static ScoreAverage of(Collection<VideoScores> scores) {
        return new ScoreAverage(scores.stream().mapToInt(VideoScores::sum).sum(), scores.size() * VideoScores.ITEMS);
    }

    public Level level() {
        if (below(18)) {
            return Level.ENTRY;
        }
        if (below(26)) {
            return Level.BEGINNER;
        }
        return below(33) ? Level.INTERMEDIATE : Level.ADVANCED;
    }

    /** 보여 주는 값. 소수 둘째 자리까지 반올림한다 */
    public double rounded() {
        return BigDecimal.valueOf(sum).divide(BigDecimal.valueOf(count), 2, RoundingMode.HALF_UP).doubleValue();
    }

    private boolean below(int tenths) {
        return sum * 10 < tenths * count;
    }
}
