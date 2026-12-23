package com.example.own.promotion.service;

import com.example.own.promotion.repository.PromotionPlanRepository;
import com.example.own.promotion.repository.PromotionRepository;
import org.springframework.stereotype.Component;

/** 모집글 쪽에서 홍보 기록을 정리할 때 쓰는 창구 */
@Component
public class PromotionRecords {

    private final PromotionRepository promotions;
    private final PromotionPlanRepository plans;

    PromotionRecords(PromotionRepository promotions, PromotionPlanRepository plans) {
        this.promotions = promotions;
        this.plans = plans;
    }

    /** 모집글이 삭제됐다. 모집글을 지우는 트랜잭션 안에서 부른다. */
    public void postDeleted(long postId) {
        promotions.deleteByPostId(postId);
        plans.deleteByPostId(postId);
    }
}
