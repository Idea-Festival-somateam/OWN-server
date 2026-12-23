package com.example.own.moderation.service;

import com.example.own.moderation.domain.ModerationCategory;
import java.util.List;

/**
 * 글이 걸리는지 AI에게 묻는 부분 (PRD v2 BR-75). 테스트는 가짜로 바꾼다.
 * AI에는 글만 보낸다. 닉네임과 userId는 넘기지 않는다 (BR-109). 원문을 로그에 남기지 않는다.
 */
public interface ContentModerator {

    /**
     * @param contents 검사할 글
     * @return 글마다 걸린 항목. contents와 순서와 개수가 같고, 걸리지 않은 글은 빈 목록이다
     * @throws com.example.own.global.error.BusinessException MODERATION_UNAVAILABLE: AI가 답하지 않음
     */
    List<List<ModerationCategory>> inspect(List<String> contents);
}
