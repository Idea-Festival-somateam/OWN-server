package com.example.own.user.domain;

/**
 * 지역 3단계 중 읍·면·동 (GET /v1/regions/dong, contracts/api/02-profile.md). 목록은 {@link RegionCatalog}에 있다.
 * 읍·면·동 코드를 받는 쓰기 API는 없다. 앱이 고르는 화면에 보여 주고, 저장은 시·군·구({@link Region}) 코드로 한다 (PRD BR-17).
 * 다른 시·군·구에는 같은 이름의 동이 많다 (예: 북구·광산구의 우산동). 화면에서는 code로 구분한다.
 *
 * @param code        행정동 코드 10자리
 * @param name        이름 (예: 신사동)
 * @param sigunguCode 속한 시·군·구 코드 5자리
 */
public record Dong(String code, String name, String sigunguCode) {
}
