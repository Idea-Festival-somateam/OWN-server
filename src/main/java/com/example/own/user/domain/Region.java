package com.example.own.user.domain;

/**
 * 활동 지역. 광주 5개 구다 (contracts/api/00-common.md 공통 값, PRD BR-17).
 * 선언 순서가 GET /v1/regions의 응답 순서다. 순서를 바꾸지 않는다.
 * 프로필의 활동 지역, 모집글, 추천에서 같이 쓴다.
 */
public enum Region {
    DONG_GU("동구"),
    SEO_GU("서구"),
    NAM_GU("남구"),
    BUK_GU("북구"),
    GWANGSAN_GU("광산구");

    private final String displayName;

    Region(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }
}
