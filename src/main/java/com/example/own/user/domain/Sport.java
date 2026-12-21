package com.example.own.user.domain;

/**
 * 운동 종목 (contracts/api/00-common.md 공통 값, PRD BR-18). 고정 목록 15개와 OTHER(기타)다.
 * 선언 순서가 GET /v1/sports의 응답 순서다. 순서를 바꾸지 않는다.
 * 프로필의 관심 종목, 모집글, 추천에서 같이 쓴다.
 */
public enum Sport {
    BADMINTON("배드민턴"),
    SOCCER("축구"),
    FUTSAL("풋살"),
    BASKETBALL("농구"),
    BASEBALL("야구"),
    VOLLEYBALL("배구"),
    TABLE_TENNIS("탁구"),
    TENNIS("테니스"),
    BOWLING("볼링"),
    RUNNING("러닝"),
    CYCLING("자전거"),
    HIKING("등산"),
    FITNESS("헬스"),
    SWIMMING("수영"),
    CLIMBING("클라이밍"),
    /** 목록에 없는 종목. 이름은 sportOther로 따로 받는다 (2~20자). */
    OTHER("기타");

    private final String displayName;

    Sport(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }
}
