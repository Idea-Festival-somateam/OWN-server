package com.example.own.promotion.controller;

import com.example.own.global.security.CurrentUser;
import com.example.own.promotion.dto.PromotionRequest;
import com.example.own.promotion.dto.PromotionResponse;
import com.example.own.promotion.dto.PromotionStatusResponse;
import com.example.own.promotion.service.PromotionSendService;
import com.example.own.promotion.service.PromotionService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 모집글 홍보 (contracts/api/12-promotion.md). 개인 모집글은 작성자, 클럽 모집글은 클럽장과 운영진만 쓴다. */
@RestController
public class PromotionController {

    private final PromotionService promotions;
    private final PromotionSendService sender;

    PromotionController(PromotionService promotions, PromotionSendService sender) {
        this.promotions = promotions;
        this.sender = sender;
    }

    /** 홍보 상태와 고를 수 있는 대상. 모집 중이 아닌 글도 볼 수 있다. */
    @GetMapping("/v1/posts/{postId}/promotion")
    public PromotionStatusResponse status(@CurrentUser Long userId, @PathVariable long postId) {
        return promotions.status(postId, userId);
    }

    /** 홍보 보내기. 모집글 하나에 한 번만 된다. */
    @PostMapping("/v1/posts/{postId}/promotion")
    @ResponseStatus(HttpStatus.CREATED)
    public PromotionResponse send(@CurrentUser Long userId, @PathVariable long postId,
                                  @Valid @RequestBody PromotionRequest request) {
        return sender.send(postId, userId, request);
    }
}
