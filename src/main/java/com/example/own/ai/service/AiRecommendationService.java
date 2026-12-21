package com.example.own.ai.service;

import com.example.own.ai.dto.AiRecommendationResponse;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.post.dto.PostSummaryResponse;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * AI 챗봇 추천 (FR-AI-01, PRD BR-24). 회원만 쓴다. 순서는 이렇다:
 * 서버가 후보를 먼저 고르고(AiCandidateFinder) → Claude가 그중에서 고른다(AiRecommender) → 고른 글을 DB 값으로 채워 돌려준다.
 * Claude를 기다리는 동안 DB 트랜잭션을 잡지 않는다. 대화 기록은 저장하지 않고 사용 횟수 제한은 없다.
 * 후보가 하나도 없으면 Claude를 부르지 않고 안내만 한다.
 */
@Service
public class AiRecommendationService {

    public static final int MAX_MESSAGE_LENGTH = 500;

    static final String NO_CANDIDATES_REPLY =
            "지금은 참가할 수 있는 모집 중인 모임이 없어요. 나중에 다시 물어보거나 직접 모집글을 올려 보세요.";

    /** Claude가 고른 글이 모두 후보 밖이어서 버렸을 때의 안내. Claude의 reply는 없는 글을 말할 수 있어 쓰지 않는다 */
    static final String NO_VALID_PICK_REPLY =
            "조건에 꼭 맞는 모임을 찾지 못했어요. 종목, 지역, 시간을 바꿔서 다시 물어봐 주세요.";

    private final AiCandidateFinder finder;
    private final AiRecommender recommender;

    AiRecommendationService(AiCandidateFinder finder, AiRecommender recommender) {
        this.finder = finder;
        this.recommender = recommender;
    }

    /**
     * @param userId  인증 토큰에서 꺼낸 사용자 ID
     * @param message 사용자가 보낸 말
     * @throws BusinessException MESSAGE_TOO_LONG: 500자를 넘을 때, USER_NOT_FOUND: 토큰은 맞지만 그 회원이 DB에 없을 때
     */
    public AiRecommendationResponse recommend(long userId, String message) {
        if (message.codePointCount(0, message.length()) > MAX_MESSAGE_LENGTH) {
            throw new BusinessException(ErrorCode.MESSAGE_TOO_LONG);
        }
        List<AiRecommender.Candidate> candidates = finder.find(userId);
        if (candidates.isEmpty()) {
            return new AiRecommendationResponse(NO_CANDIDATES_REPLY, List.of());
        }

        AiRecommender.Selection selection = recommender.choose(message, candidates);
        // 안내 문장이 비었거나 형식이 깨진 응답은 쓸 수 없다 (FR-AI-03). 조건 추천으로 대신하지 않는다
        if (selection == null || selection.reply() == null || selection.reply().isBlank() || selection.picks() == null) {
            throw new BusinessException(ErrorCode.AI_UNAVAILABLE);
        }

        // Claude가 고른 글은 후보 안에 있는 것만 받는다 (이중으로 고른 글은 한 번만)
        Set<Long> candidateIds = candidates.stream().map(AiRecommender.Candidate::postId).collect(Collectors.toSet());
        Map<Long, String> reasons = new LinkedHashMap<>();
        for (AiRecommender.Pick pick : selection.picks()) {
            if (pick != null && candidateIds.contains(pick.postId()) && pick.reason() != null && !pick.reason().isBlank()) {
                reasons.putIfAbsent(pick.postId(), pick.reason());
            }
        }

        // 화면에 나가는 모집글 정보는 Claude가 쓴 것이 아니라 DB 값이다
        Map<Long, PostSummaryResponse> summaries = finder.summaries(List.copyOf(reasons.keySet())).stream()
                .collect(Collectors.toMap(PostSummaryResponse::postId, Function.identity()));
        List<AiRecommendationResponse.Item> items = reasons.entrySet().stream()
                .filter(entry -> summaries.containsKey(entry.getKey()))
                .map(entry -> new AiRecommendationResponse.Item(summaries.get(entry.getKey()), entry.getValue()))
                .toList();
        if (items.isEmpty() && !selection.picks().isEmpty()) {
            return new AiRecommendationResponse(NO_VALID_PICK_REPLY, List.of());
        }
        return new AiRecommendationResponse(selection.reply(), items);
    }
}
