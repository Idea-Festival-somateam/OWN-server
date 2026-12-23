package com.example.own.user.domain;

/**
 * 지역 3단계 중 시·도 (GET /v1/regions/sido, contracts/api/02-profile.md). 목록은 {@link RegionCatalog}에 있다.
 *
 * @param code 행정 코드 2자리 (예: 서울 "11", 전남광주통합특별시 "12")
 * @param name 정식 이름 (예: 서울특별시)
 */
public record Sido(String code, String name) {
}
