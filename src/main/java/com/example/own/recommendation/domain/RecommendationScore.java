package com.example.own.recommendation.domain;

import com.example.own.global.config.ClockConfig;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostConditions;
import com.example.own.post.domain.TimeSlot;
import com.example.own.user.domain.Level;
import com.example.own.user.domain.PreferredTime;
import java.time.DayOfWeek;
import java.time.ZonedDateTime;
import java.util.Collection;

/**
 * 추천 점수 (PRD BR-23). 운동 수준, 평일·주말, 시간대 중 맞는 항목 수(0~3)이고 세 항목은 같은 비중이다.
 * 선호 시간 조합은 나눠서 센다: 모임 날짜가 고른 조합 중 하나의 평일·주말과 같으면 dayType이,
 * 모임 시작 시각(한국 시간)이 고른 조합 중 하나의 시간대에 들어가면 timeSlot이 맞는다.
 * 예: '평일 저녁'만 고른 사람에게 주말 저녁 모임은 timeSlot만 맞는다.
 */
public record RecommendationScore(boolean level, boolean dayType, boolean timeSlot) {

    public int score() {
        return (level ? 1 : 0) + (dayType ? 1 : 0) + (timeSlot ? 1 : 0);
    }

    /**
     * @param userLevel 그 모집글 종목에 정해 둔 내 수준. 정하지 않았으면 null
     */
    public static RecommendationScore of(Post post, Level userLevel, Collection<PreferredTime> preferredTimes) {
        ZonedDateTime start = post.getStartAt().atZone(ClockConfig.SEOUL);
        boolean weekend = start.getDayOfWeek() == DayOfWeek.SATURDAY || start.getDayOfWeek() == DayOfWeek.SUNDAY;
        TimeSlot slot = TimeSlot.of(start.getHour());
        boolean dayType = preferredTimes.stream().anyMatch(time -> isWeekend(time) == weekend);
        boolean timeSlot = preferredTimes.stream().anyMatch(time -> slotOf(time) == slot);
        return new RecommendationScore(levelMatches(post.getConditions(), userLevel), dayType, timeSlot);
    }

    /** 수준 조건이 없으면 누구나 참가할 수 있으므로 맞은 것으로 센다 (BR-23). */
    static boolean levelMatches(PostConditions conditions, Level userLevel) {
        if (conditions.levelMin() == null && conditions.levelMax() == null) {
            return true;
        }
        if (userLevel == null) {
            return false;
        }
        return (conditions.levelMin() == null || userLevel.compareTo(conditions.levelMin()) >= 0)
                && (conditions.levelMax() == null || userLevel.compareTo(conditions.levelMax()) <= 0);
    }

    private static boolean isWeekend(PreferredTime time) {
        return time.name().startsWith("WEEKEND_");
    }

    private static TimeSlot slotOf(PreferredTime time) {
        return TimeSlot.valueOf(time.name().substring(time.name().indexOf('_') + 1));
    }
}
