package com.example.own.promotion.service;

import com.example.own.promotion.domain.PromotionDraft;
import org.springframework.stereotype.Service;

/** 홍보 문구 초안 받기 (PRD v2 BR-93, BR-94). AI를 기다리는 동안 DB 커넥션을 잡지 않게 트랜잭션을 두지 않는다. */
@Service
public class PromotionDraftService {

    private final PromotionService promotions;
    private final PromotionWriter writer;

    PromotionDraftService(PromotionService promotions, PromotionWriter writer) {
        this.promotions = promotions;
        this.writer = writer;
    }

    /** 몇 번이든 다시 받을 수 있다. 마지막 초안을 기억해 두고 보낼 때 고쳤는지 비교한다. */
    public PromotionDraft draft(long postId, long userId) {
        PromotionDraft draft = writer.write(promotions.draftFacts(postId, userId));
        promotions.rememberDraft(postId, userId, draft);
        return draft;
    }
}
