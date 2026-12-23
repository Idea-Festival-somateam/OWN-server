package com.example.own.user.domain;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import java.util.List;
import java.util.Objects;

/**
 * 지역 = 시·군·구 하나 (contracts/api/00-common.md 공통 값, PRD BR-17). 서비스 지역은 전국이다.
 * 프로필의 활동 지역, 모집글, 모집글 검색, 추천에서 같이 쓴다.
 *
 * <p>요청·응답과 DB에는 행정 코드 5자리 문자열(code)만 오간다 (예: 서울 강남구 "11680", 광주 북구 "12300").
 * 이름으로 구분하지 않는 이유는 같은 이름이 여러 시·도에 있어서다 (북구, 중구, 고성군 등).
 * 목록은 {@link RegionCatalog}가 행정동 데이터 파일에서 읽는다. 없는 코드는 {@link #of(String)}가 거절하고,
 * 요청에서는 GlobalExceptionHandler가 INVALID_REQUEST(400)로 돌려준다.
 *
 * <p>2026-12-23 전까지는 광주 5개 구 enum이었다. 옛 값은 db/changes/2026-12-23_region_nationwide.sql이 바꾼다:
 * DONG_GU 12210, SEO_GU 12240, NAM_GU 12270, BUK_GU 12300, GWANGSAN_GU 12330. 옛 값은 어디서도 받지 않는다.
 *
 * <p>이 클래스에 Region 타입의 public static 필드(상수)를 두지 않는다. Spring은 쿼리 파라미터 변환에 실패하면
 * 값과 이름이 같은 public static 필드를 찾아 쓰므로, 상수가 있으면 region=상수이름이 통과해 버린다.
 */
public final class Region {

    /**
     * 전국 목록. RegionCatalog가 아니라 여기서 들고 있는 이유는 두 클래스가 서로의 초기화를 기다리다
     * null을 보는 일을 막기 위해서다 (RegionCatalog.load가 Region을 만드니, 어느 쪽을 먼저 써도 Region이 먼저 뜨게 한다).
     */
    static final RegionCatalog CATALOG = RegionCatalog.load();

    private final String code;
    private final String sigunguName;
    private final Sido sido;
    private final String displayName;

    Region(String code, String sigunguName, Sido sido, String displayName) {
        this.code = code;
        this.sigunguName = sigunguName;
        this.sido = sido;
        this.displayName = displayName;
    }

    /**
     * 코드로 찾는다. JSON 요청 본문과 쿼리 파라미터(Spring 변환기가 이 메서드를 쓴다)가 모두 여기를 거친다.
     *
     * @throws IllegalArgumentException 없는 코드
     */
    @JsonCreator
    public static Region of(String code) {
        Region region = CATALOG.sigungu(code);
        if (region == null) {
            throw new IllegalArgumentException("없는 지역 코드다: " + code);
        }
        return region;
    }

    /** 전국 시·군·구. 시·도 순서, 그 안에서 시·군·구 순서다. 이 순서가 GET /v1/regions의 응답 순서다. */
    public static List<Region> values() {
        return CATALOG.sigungus();
    }

    /** 행정 코드 5자리. 요청·응답·DB에 쓰는 값이다. */
    @JsonValue
    public String code() {
        return code;
    }

    /**
     * 시·군·구 이름 (예: 강남구, 고양시 덕양구). 지역 3단계 목록에서 쓴다.
     * name()이라고 하지 않은 이유: enum 시절의 name()은 코드(BUK_GU)였다. 같은 이름이면 코드를 기대한 곳이 조용히 틀린다.
     */
    public String sigunguName() {
        return sigunguName;
    }

    public Sido sido() {
        return sido;
    }

    /** 시·도를 붙인 이름 (예: 서울 강남구, 광주 북구). 시·도 없이 봐도 구분된다. GET /v1/regions와 AI 추천 문구에 쓴다. */
    public String displayName() {
        return displayName;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Region other && code.equals(other.code);
    }

    @Override
    public int hashCode() {
        return Objects.hash(code);
    }

    @Override
    public String toString() {
        return code;
    }
}
