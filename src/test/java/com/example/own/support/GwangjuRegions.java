package com.example.own.support;

import com.example.own.user.domain.Region;

/**
 * 테스트에서 자주 쓰는 옛 광주 5개 구 (전남광주통합특별시 안, 행정동 2026-10-01 기준).
 * Region에 상수를 두지 않는 이유는 Region의 설명에 있다.
 */
public final class GwangjuRegions {

    public static final Region DONG_GU = Region.of("12210");
    public static final Region SEO_GU = Region.of("12240");
    public static final Region NAM_GU = Region.of("12270");
    public static final Region BUK_GU = Region.of("12300");
    public static final Region GWANGSAN_GU = Region.of("12330");

    private GwangjuRegions() {
    }
}
