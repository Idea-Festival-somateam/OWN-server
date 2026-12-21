package com.example.own.ai.service;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.StructuredMessage;
import com.anthropic.models.messages.StructuredMessageCreateParams;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Claude API로 후보 중에서 고른다 (PRD BR-24). 모델과 키는 환경 변수(ANTHROPIC_MODEL, ANTHROPIC_API_KEY)로 받고
 * 키는 로그에 남기지 않는다. 키가 비어 있으면 호출하지 않고 AI_UNAVAILABLE이다.
 * 답은 JSON 스키마로 받는다(structured outputs). 사용 횟수 제한은 없고 대화 기록은 저장하지 않는다.
 * 재시도는 하지 않는다: 늦으면 사용자가 기다리는 시간이 늘기만 해서, 시간 안에 못 받으면 바로 알린다.
 */
@Component
public class ClaudeAiRecommender implements AiRecommender {

    private static final Logger log = LoggerFactory.getLogger(ClaudeAiRecommender.class);

    /** 추천 5개와 이유, 안내 문장이 들어가기에 넉넉하다 */
    static final long MAX_TOKENS = 4000L;

    /** Claude가 돌려주는 JSON. 필드 이름이 스키마가 된다 */
    record Output(String reply, List<Recommendation> recommendations) {
    }

    record Recommendation(long postId, String reason) {
    }

    private final String apiKey;
    private final String model;
    private final Duration timeout;
    private volatile AnthropicClient client;

    ClaudeAiRecommender(@Value("${own.ai.api-key:}") String apiKey, @Value("${own.ai.model:claude-sonnet-5-5}") String model,
                        @Value("${own.ai.timeout:30s}") Duration timeout) {
        this.apiKey = apiKey;
        this.model = model;
        this.timeout = timeout;
        if (apiKey.isBlank()) {
            log.warn("Anthropic API 키가 비어 있다. AI 챗봇 추천을 쓸 수 없다 (환경 변수 ANTHROPIC_API_KEY)");
        }
    }

    @Override
    public Selection choose(String message, List<Candidate> candidates) {
        if (apiKey.isBlank()) {
            throw new BusinessException(ErrorCode.AI_UNAVAILABLE);
        }
        StructuredMessageCreateParams<Output> params = MessageCreateParams.builder()
                .model(model)
                .maxTokens(MAX_TOKENS)
                .system(ClaudePrompt.SYSTEM)
                .outputConfig(Output.class)
                .addUserMessage(ClaudePrompt.user(message, candidates))
                .build();
        StructuredMessage<Output> response = client().messages().create(params);

        Optional<Output> output = response.content().stream()
                .flatMap(block -> block.text().stream())
                .map(text -> text.text())
                .findFirst();
        Output result = output.orElseThrow(() -> new BusinessException(ErrorCode.AI_UNAVAILABLE));
        List<Pick> picks = result.recommendations() == null ? List.of() : result.recommendations().stream()
                .map(r -> new Pick(r.postId(), r.reason())).toList();
        return new Selection(result.reply(), picks);
    }

    private AnthropicClient client() {
        AnthropicClient local = client;
        if (local == null) {
            synchronized (this) {
                local = client;
                if (local == null) {
                    local = AnthropicOkHttpClient.builder().apiKey(apiKey).timeout(timeout).maxRetries(0).build();
                    client = local;
                }
            }
        }
        return local;
    }
}
