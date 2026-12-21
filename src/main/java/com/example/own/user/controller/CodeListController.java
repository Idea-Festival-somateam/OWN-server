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
 * 목록은 코드에 고정된 값이라 DB를 읽지 않는다.
 */
@RestController
public class CodeListController {

    private static final List<CodeNameResponse> SPORTS = Arrays.stream(Sport.values())
            .map(sport -> new CodeNameResponse(sport.name(), sport.displayName()))
            .toList();

    private static final List<CodeNameResponse> REGIONS = Arrays.stream(Region.values())
            .map(region -> new CodeNameResponse(region.name(), region.displayName()))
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
