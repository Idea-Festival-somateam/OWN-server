package com.example.own.promotion.service;

import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.global.error.ErrorResponse.Detail;
import com.example.own.global.persistence.DeadlockRetry;
import com.example.own.moderation.domain.ModerationCategory;
import com.example.own.moderation.service.ContentModerator;
import com.example.own.promotion.dto.PromotionRequest;
import com.example.own.promotion.dto.PromotionResponse;
import java.util.EnumSet;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * 직접 홍보 보내기 (PRD v2 BR-88~93). 문구를 AI로 검사한 뒤 보낸다.
 * AI를 기다리는 동안 DB 커넥션을 잡지 않게 이 클래스에는 트랜잭션을 두지 않는다.
 */
@Service
public class PromotionSendService {

    private final PromotionService promotions;
    private final ContentModerator moderator;

    PromotionSendService(PromotionService promotions, ContentModerator moderator) {
        this.promotions = promotions;
        this.moderator = moderator;
    }

    /**
     * @throws BusinessException CONTENT_FLAGGED, MODERATION_UNAVAILABLE: 보내지 않고, 보낸 것으로도 걸린 횟수로도 치지 않는다.
     *                           나머지는 {@link PromotionService#send}
     */
    public PromotionResponse send(long postId, long userId, PromotionRequest request) {
        PromotionService.Order order = new PromotionService.Order(postId, userId,
                EnumSet.copyOf(request.audiences()), request.message(), false, false);
        promotions.checkSendable(order);
        inspect(request.message());
        // 검사하는 동안 마감되거나 다른 운영진이 먼저 보냈을 수 있어서, 보낼 때 규칙을 다시 본다
        return PromotionResponse.from(DeadlockRetry.run(() -> promotions.send(order)));
    }

    private void inspect(String message) {
        List<ModerationCategory> found = moderator.inspect(List.of(message)).getFirst();
        if (!found.isEmpty()) {
            throw new BusinessException(ErrorCode.CONTENT_FLAGGED,
                    found.stream().map(category -> new Detail("message", category.name())).toList());
        }
    }
}
