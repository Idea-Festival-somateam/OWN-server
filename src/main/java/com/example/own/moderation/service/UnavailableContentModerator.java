package com.example.own.moderation.service;

import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.moderation.domain.ModerationCategory;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * AI 검사를 붙이기 전까지 쓰는 자리 (#142, #143에서 Claude를 부르는 구현으로 바꾼다).
 * 'AI가 답하지 않음'과 같게 해서, 검사하지 않은 글을 통과한 것으로 치지 않는다 (PRD v2 BR-77, BR-78).
 */
@Component
class UnavailableContentModerator implements ContentModerator {

    @Override
    public List<List<ModerationCategory>> inspect(List<String> contents) {
        throw new BusinessException(ErrorCode.MODERATION_UNAVAILABLE);
    }
}
