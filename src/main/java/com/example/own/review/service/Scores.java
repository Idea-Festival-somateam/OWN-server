package com.example.own.review.service;

import com.example.own.review.domain.LevelComparison;
import com.example.own.review.dto.GameResultResponse.LevelCounts;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Objects;

/** 평균과 개수 계산. 경기 결과와 프로필이 같이 쓴다. */
final class Scores {

    private Scores() {
    }

    /** 소수 첫째 자리까지 반올림한 평균. 점수가 없으면 null */
    static Double average(List<Integer> scores) {
        List<Integer> given = scores.stream().filter(Objects::nonNull).toList();
        if (given.isEmpty()) {
            return null;
        }
        long sum = given.stream().mapToLong(Integer::longValue).sum();
        return BigDecimal.valueOf(sum).divide(BigDecimal.valueOf(given.size()), 1, RoundingMode.HALF_UP).doubleValue();
    }

    static LevelCounts counts(List<LevelComparison> comparisons) {
        return new LevelCounts(count(comparisons, LevelComparison.HIGHER), count(comparisons, LevelComparison.SAME),
                count(comparisons, LevelComparison.LOWER));
    }

    private static int count(List<LevelComparison> comparisons, LevelComparison value) {
        return (int) comparisons.stream().filter(value::equals).count();
    }
}
