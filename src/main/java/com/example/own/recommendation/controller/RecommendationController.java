package com.example.own.recommendation.controller;

import com.example.own.global.page.PageResponse;
import com.example.own.global.security.CurrentUser;
import com.example.own.post.service.PostListService;
import com.example.own.recommendation.domain.RecommendationSort;
import com.example.own.recommendation.dto.RecommendationResponse;
import com.example.own.recommendation.service.RecommendationService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 조건 추천 (contracts/api/04-recommendation-ai.md). 회원만 쓸 수 있다. */
@RestController
public class RecommendationController {

    private final RecommendationService service;

    public RecommendationController(RecommendationService service) {
        this.service = service;
    }

    /** 내 활동 지역·관심 종목에 맞는 모집 중인 글을 점수순(기본)·일정순·최신순으로 20개씩 준다. 없으면 빈 배열이다. */
    @GetMapping("/v1/recommendations")
    public PageResponse<RecommendationResponse> recommendations(
            @CurrentUser Long userId,
            @RequestParam(defaultValue = "SCORE") RecommendationSort sort,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "" + PostListService.DEFAULT_SIZE) int size) {
        return service.recommend(userId, sort, page, size);
    }
}
