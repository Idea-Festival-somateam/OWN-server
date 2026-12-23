package com.example.own.user.controller;

import com.example.own.user.domain.Region;
import com.example.own.user.domain.Sport;
import com.example.own.user.dto.CodeNameResponse;
import java.util.Arrays;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 운동 종목·활동 지역 목록 (contracts/api/02-profile.md, PRD FR-PROF-03·04, BR-17·18).
 * 권한은 '공개'다. SecurityConfig의 공개 목록에 들어 있다.
 * 목록은 코드(종목)와 지역 데이터 파일(RegionCatalog)에서 오고 DB를 읽지 않는다.
 */
@RestController
public class CodeListController {

    private static final List<CodeNameResponse> SPORTS = Arrays.stream(Sport.values())
            .map(sport -> new CodeNameResponse(sport.name(), sport.displayName()))
            .toList();

    /** 전국 시·군·구 256개. code는 행정 코드 5자리, name은 시·도를 붙인 이름(예: 서울 강남구)이다 (BR-17) */
    private static final List<CodeNameResponse> REGIONS = Region.values().stream()
            .map(region -> new CodeNameResponse(region.code(), region.displayName()))
            .toList();

    @GetMapping("/v1/sports")
    public List<CodeNameResponse> sports() {
        return SPORTS;
    }

    @GetMapping("/v1/regions")
    public List<CodeNameResponse> regions() {
        return REGIONS;
    }
}
