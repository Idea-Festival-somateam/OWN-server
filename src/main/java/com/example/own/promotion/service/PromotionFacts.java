package com.example.own.promotion.service;

import com.example.own.global.config.ClockConfig;
import com.example.own.post.domain.LevelBasis;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostConditions;
import com.example.own.user.domain.Gender;
import com.example.own.user.domain.Level;
import com.example.own.user.domain.Sport;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 홍보 문구에 쓰는 모집글 내용. AI에는 이것만 보낸다 (PRD v2 BR-94, 10장). 제목, 설명, 작성자, 받는 사람은 넣지 않는다.
 */
record PromotionFacts(String sport, String schedule, String place, int remainingSeats, String conditions) {

    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("M월 d일(E) HH:mm", Locale.KOREAN);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.KOREAN);

    static PromotionFacts of(Post post) {
        var start = post.getStartAt().atZone(ClockConfig.SEOUL);
        var end = post.getEndAt().atZone(ClockConfig.SEOUL);
        return new PromotionFacts(
                post.getSport() == Sport.OTHER ? oneLine(post.getSportOther()) : post.getSport().displayName(),
                WHEN.format(start) + "~" + (start.toLocalDate().equals(end.toLocalDate()) ? TIME : WHEN).format(end),
                oneLine(post.getPlace()),
                post.getCapacity() - post.getConfirmedCount(),
                conditions(post.getConditions()));
    }

    /** AI가 문구를 쓰지 못할 때의 정해진 문구: 종목, 날짜, 장소, 남은 자리 (BR-93) */
    String template() {
        return sport + " 같이 하실 분을 찾아요! " + schedule + ", " + place + "에서 만나요. " + remainingSeats
                + "자리 남았어요.";
    }

    private static String conditions(PostConditions c) {
        List<String> parts = new ArrayList<>();
        if (c.levelMin() != null || c.levelMax() != null) {
            parts.add((c.levelBasis() == LevelBasis.OWN_LEVEL ? "OWN 등급 " : "운동 수준 ")
                    + range(name(c.levelMin()), name(c.levelMax())));
        }
        if (c.gender() != null) {
            parts.add(c.gender() == Gender.FEMALE ? "여성만" : "남성만");
        }
        if (c.ageMin() != null || c.ageMax() != null) {
            parts.add("나이 " + range(c.ageMin() == null ? null : c.ageMin() + "세",
                    c.ageMax() == null ? null : c.ageMax() + "세"));
        }
        if (c.attendanceRateMin() != null) {
            parts.add("출석률 " + c.attendanceRateMin() + "% 이상");
        }
        return parts.isEmpty() ? "없음" : String.join(", ", parts);
    }

    private static String range(String min, String max) {
        if (min != null && min.equals(max)) {
            return min + "만";
        }
        return min == null ? max + " 이하" : max == null ? min + " 이상" : min + "~" + max;
    }

    private static String name(Level level) {
        return level == null ? null : switch (level) {
            case ENTRY -> "입문";
            case BEGINNER -> "초급";
            case INTERMEDIATE -> "중급";
            case ADVANCED -> "고급";
        };
    }

    /** 줄바꿈과 꺾쇠를 바꿔서 사람이 쓴 장소나 종목 이름이 프롬프트의 형식을 흉내 내지 못하게 한다 */
    private static String oneLine(String text) {
        return text.replaceAll("\\s+", " ").replace('<', '＜').replace('>', '＞').strip();
    }
}
