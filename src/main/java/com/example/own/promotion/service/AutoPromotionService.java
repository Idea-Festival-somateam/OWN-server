package com.example.own.promotion.service;

import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.global.persistence.DeadlockRetry;
import com.example.own.promotion.domain.PromotionDraft;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 자동 홍보 보내기 (PRD v2 BR-93). 인원 부족 알림(BR-86)을 보낼 때 한 번 부른다. 알림 조건은 부르는 쪽이 판단한다.
 * 아직 부르는 곳이 없다. 인원 부족 알림(이슈 #146)이 생기면 거기서 부른다.
 */
@Service
public class AutoPromotionService {

    private static final Logger log = LoggerFactory.getLogger(AutoPromotionService.class);
    /** 문구를 쓰는 동안 상황이 바뀌면 나올 수 있는 결과. 보내지 않고 끝낸다 */
    private static final Set<ErrorCode> SKIPPED = Set.of(ErrorCode.POST_NOT_FOUND, ErrorCode.POST_NOT_OPEN,
            ErrorCode.PROMOTION_ALREADY_SENT, ErrorCode.PROMOTION_NO_TARGET);

    private final PromotionService promotions;
    private final PromotionWriter writer;

    AutoPromotionService(PromotionService promotions, PromotionWriter writer) {
        this.promotions = promotions;
        this.writer = writer;
    }

    /**
     * 자동 홍보를 켠 글이면 AI 문구로 고를 수 있는 대상 전부에게 보내고 작성자에게 알린다.
     * 꺼져 있거나, 모집 중이 아니거나, 이미 보냈거나, 받을 사람이 없으면 아무것도 하지 않는다.
     * AI를 기다리므로 DB 트랜잭션 밖에서 부른다. 안에서 부르면 예외가 난다.
     *
     * @return 보냈으면 true
     */
    @Transactional(propagation = Propagation.NEVER)
    public boolean sendIfEnabled(long postId) {
        Optional<PromotionFacts> facts = promotions.autoFacts(postId);
        if (facts.isEmpty()) {
            return false;
        }
        PromotionDraft draft = writer.write(facts.get());
        try {
            return DeadlockRetry.run(() -> promotions.sendAuto(postId, facts.get(), draft));
        } catch (BusinessException e) {
            if (!SKIPPED.contains(e.errorCode())) {
                throw e;
            }
            log.info("자동 홍보를 보내지 않았다 postId={} reason={}", postId, e.errorCode());
            return false;
        }
    }
}
