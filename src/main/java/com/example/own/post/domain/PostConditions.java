package com.example.own.post.domain;

import com.example.own.user.domain.Gender;
import com.example.own.user.domain.Level;

/**
 * 참가 조건 (PRD BR-02). 값이 null이면 그 조건은 없다.
 *
 * @param attendanceRateMin 출석률(%)이 이 값 이상이어야 한다 (PRD v2 BR-69)
 */
public record PostConditions(Level levelMin, Level levelMax, Gender gender, Integer ageMin, Integer ageMax,
                             Integer attendanceRateMin) {

    public static final PostConditions NONE = new PostConditions(null, null, null, null, null, null);
}
