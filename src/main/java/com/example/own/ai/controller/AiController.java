package com.example.own.ai.controller;

import com.example.own.ai.dto.AiRecommendationRequest;
import com.example.own.ai.dto.AiRecommendationResponse;
import com.example.own.ai.service.AiRecommendationService;
import com.example.own.global.security.CurrentUser;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** AI 챗봇 추천 (contracts/api/04-recommendation-ai.md). 회원만 쓸 수 있다. */
@RestController
public class AiController {

    private final AiRecommendationService service;

    public AiController(AiRecommendationService service) {
        this.service = service;
    }

    /** 자연어 요청에 맞는 모집글을 Claude가 후보 중에서 골라 이유와 함께 답한다. 대화 기록은 저장하지 않는다. */
    @PostMapping("/v1/ai/recommendations")
    public AiRecommendationResponse recommend(@CurrentUser Long userId,
                                              @Valid @RequestBody AiRecommendationRequest request) {
        return service.recommend(userId, request.message());
    }
}
