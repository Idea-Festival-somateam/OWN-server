package com.example.own.user.domain;

import java.util.List;

/**
 * 지역 3단계 중 시·도 (GET /v1/regions/sido, contracts/api/02-profile.md).
 * 서비스 지역은 광주뿐이라 하나만 둔다 (PRD 2.3 '광주 밖 지역'은 범위 밖, BR-17).
 * 다른 시·도를 열면 PRD를 먼저 바꾸고 여기에 더한다.
 * 2026년에 행정상 시·도는 '전남광주통합특별시'가 됐지만, 서비스 범위는 옛 광주광역시 5개 구라서 이름을 '광주'로 둔다.
 * 통합 시·도 이름을 쓰면 전남 시·군이 없는 이유를 화면에서 설명해야 한다.
 */
public enum Sido {
    GWANGJU("광주", List.of(Region.values()));

    private final String displayName;
    private final List<Region> sigungus;

    Sido(String displayName, List<Region> sigungus) {
        this.displayName = displayName;
        this.sigungus = sigungus;
    }

    public String displayName() {
        return displayName;
    }

    /** 이 시·도의 시·군·구. Region 선언 순서대로다. */
    public List<Region> sigungus() {
        return sigungus;
    }
}
