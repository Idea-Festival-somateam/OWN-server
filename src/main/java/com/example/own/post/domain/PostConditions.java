package com.example.own.post.domain;

import com.example.own.user.domain.Gender;
import com.example.own.user.domain.Level;

/**
 * 참가 조건 (PRD BR-02). 값이 null이면 그 조건은 없다.
 *
 * @param levelBasis        수준 조건을 무엇과 비교하는지. null이면 SELF다 (PRD v2 BR-106)
 * @param attendanceRateMin 출석률(%)이 이 값 이상이어야 한다 (PRD v2 BR-69)
 */
public record PostConditions(Level levelMin, Level levelMax, Gender gender, Integer ageMin, Integer ageMax,
                             LevelBasis levelBasis, Integer attendanceRateMin) {

    public PostConditions {
        if (levelBasis == null) {
            levelBasis = LevelBasis.SELF;
        }
    }

    /** 수준을 본인 수준으로 비교하는 조건 */
    public PostConditions(Level levelMin, Level levelMax, Gender gender, Integer ageMin, Integer ageMax,
                          Integer attendanceRateMin) {
        this(levelMin, levelMax, gender, ageMin, ageMax, null, attendanceRateMin);
    }

    public static final PostConditions NONE = new PostConditions(null, null, null, null, null, null);
}
