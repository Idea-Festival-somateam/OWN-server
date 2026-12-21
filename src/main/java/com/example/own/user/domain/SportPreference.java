package com.example.own.user.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

/**
 * 관심 종목 하나와 그 종목의 운동 수준 (PRD BR-18, BR-19, contracts/api/02-profile.md의 sports).
 * sport가 OTHER일 때만 sportOther(2~20자)에 종목 이름이 들어간다. 검증은 선호 조건 저장(PUT /v1/me/preferences)에서 한다.
 */
@Embeddable
public class SportPreference {

    public static final int SPORT_OTHER_MAX_LENGTH = 20;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Sport sport;

    @Column(name = "sport_other", length = SPORT_OTHER_MAX_LENGTH)
    private String sportOther;

    @Enumerated(EnumType.STRING)
    @Column(name = "sport_level", nullable = false, length = 20)
    private Level level;

    protected SportPreference() {
    }

    public SportPreference(Sport sport, String sportOther, Level level) {
        this.sport = sport;
        this.sportOther = sportOther;
        this.level = level;
    }

    public Sport getSport() {
        return sport;
    }

    public String getSportOther() {
        return sportOther;
    }

    public Level getLevel() {
        return level;
    }
}
