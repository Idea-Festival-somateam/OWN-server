package com.example.own.user.dto;

import com.example.own.user.domain.RegionLevel;

/**
 * 지역 3단계 목록의 항목 하나 (contracts/api/02-profile.md).
 * parentCode는 바로 위 단계의 code다. 시·도는 위 단계가 없어 null이다.
 */
public record RegionResponse(String code, String name, String parentCode, RegionLevel level) {
}
