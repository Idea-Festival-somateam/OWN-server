package com.example.own.ai.service;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.errors.AnthropicException;
import com.anthropic.errors.AnthropicIoException;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.errors.GatewayTimeoutException;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.StopReason;
import com.anthropic.models.messages.StructuredMessage;
import com.anthropic.models.messages.StructuredMessageCreateParams;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import java.io.InterruptedIOException;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Claude API로 후보 중에서 고른다 (PRD BR-24). 모델과 키는 환경 변수(ANTHROPIC_MODEL, ANTHROPIC_API_KEY)로 받고
 * 키는 로그에 남기지 않는다. 키가 비어 있으면 호출하지 않고 AI_UNAVAILABLE이다.
 * 답은 JSON 스키마로 받는다(structured outputs). 사용 횟수 제한은 없고 대화 기록은 저장하지 않는다.
 * 재시도는 하지 않는다: 늦으면 사용자가 기다리는 시간이 늘기만 해서, 시간 안에 못 받으면 바로 알린다.
 *
 * <p>실패는 모두 BusinessException으로 바꿔서 던진다 (FR-AI-03). 조건 추천으로 대신하지 않는다 (BR-24).
 * <ul>
 *   <li>AI_TIMEOUT: 정한 시간 안에 답이 오지 않았다 (연결·읽기 시간 초과, Claude 쪽 504)</li>
 *   <li>AI_UNAVAILABLE: 그 밖의 모든 실패. 장애(5xx, 과부하), 사용량 제한(429), 키 오류(401·403), 네트워크 끊김,
 *       비어 있는 응답, JSON 형식 오류, 답이 잘림(max_tokens), Claude가 답을 거절함(refusal)</li>
 * </ul>
 * 로그에는 실패 종류와 HTTP 상태만 남긴다. 요청·응답 내용(사용자의 말, 모집글)과 키는 남기지 않는다.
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
    private final String baseUrl;
    private volatile AnthropicClient client;

    @Autowired
    ClaudeAiRecommender(@Value("${own.ai.api-key:}") String apiKey, @Value("${own.ai.model:claude-sonnet-5-5}") String model,
                        @Value("${own.ai.timeout:30s}") Duration timeout) {
        this(apiKey, model, timeout, "");
    }

    /** @param baseUrl 비어 있으면 Anthropic 기본 주소. 테스트에서 가짜 서버를 가리킬 때만 쓴다 */
    ClaudeAiRecommender(String apiKey, String model, Duration timeout, String baseUrl) {
        this.apiKey = apiKey;
        this.model = model;
        this.timeout = timeout;
        this.baseUrl = baseUrl;
        if (apiKey.isBlank()) {
            log.warn("Anthropic API 키가 비어 있다. AI 챗봇 추천을 쓸 수 없다 (환경 변수 ANTHROPIC_API_KEY)");
        }
    }

    @Override
    public Selection choose(String message, List<Candidate> candidates) {
        if (apiKey.isBlank()) {
            throw new BusinessException(ErrorCode.AI_UNAVAILABLE);
        }
        try {
            return call(message, candidates);
        } catch (BusinessException e) {
            throw e;
        } catch (RuntimeException e) {
            throw failure(e);
        }
    }

    private Selection call(String message, List<Candidate> candidates) {
        StructuredMessageCreateParams<Output> params = MessageCreateParams.builder()
                .model(model)
                .maxTokens(MAX_TOKENS)
                .system(ClaudePrompt.SYSTEM)
                .outputConfig(Output.class)
                .addUserMessage(ClaudePrompt.user(message, candidates))
                .build();
        StructuredMessage<Output> response = client().messages().create(params);

        // 안전 장치가 답을 거절하면 내용이 없다. 잘린 답은 JSON이 깨져서 위에서 형식 오류로 걸린다
        if (response.stopReason().filter(reason -> reason == StopReason.REFUSAL).isPresent()) {
            log.warn("Claude가 AI 추천 답을 거절했다 (refusal)");
            throw new BusinessException(ErrorCode.AI_UNAVAILABLE);
        }
        Optional<Output> output = response.content().stream()
                .flatMap(block -> block.text().stream())
                .map(text -> text.text())
                .findFirst();
        Output result = output.orElseThrow(() -> {
            log.warn("Claude 응답에 글이 없다 (stopReason={})", response.stopReason().orElse(null));
            return new BusinessException(ErrorCode.AI_UNAVAILABLE);
        });
        List<Pick> picks = result.recommendations() == null ? List.of() : result.recommendations().stream()
                .map(r -> new Pick(r.postId(), r.reason())).toList();
        return new Selection(result.reply(), picks);
    }

    /** SDK 예외를 계약의 에러 코드로 바꾼다. 내용은 로그에 남기지 않고 종류와 상태만 남긴다. */
    static BusinessException failure(RuntimeException e) {
        if (isTimeout(e)) {
            log.warn("Claude 응답 시간 초과 ({})", e.getClass().getSimpleName());
            return new BusinessException(ErrorCode.AI_TIMEOUT);
        }
        if (e instanceof AnthropicServiceException service) {
            log.warn("Claude API 오류 status={} type={}", service.statusCode(), service.getClass().getSimpleName());
        } else if (e instanceof AnthropicException) {
            // 연결 끊김, 응답 형식 오류(JSON을 읽을 수 없음) 등
            log.warn("Claude 호출 실패 ({})", e.getClass().getSimpleName());
        } else {
            log.error("AI 추천 중 예상하지 못한 오류 ({})", e.getClass().getName());
        }
        return new BusinessException(ErrorCode.AI_UNAVAILABLE);
    }

    private static boolean isTimeout(Throwable e) {
        if (e instanceof GatewayTimeoutException) {
            return true;
        }
        if (e instanceof AnthropicIoException) {
            for (Throwable cause = e; cause != null; cause = cause.getCause()) {
                if (cause instanceof InterruptedIOException) { // SocketTimeoutException도 여기에 속한다
                    return true;
                }
                if (cause.getCause() == cause) {
                    break;
                }
            }
        }
        return false;
    }

    private AnthropicClient client() {
        AnthropicClient local = client;
        if (local == null) {
            synchronized (this) {
                local = client;
                if (local == null) {
                    AnthropicOkHttpClient.Builder builder = AnthropicOkHttpClient.builder()
                            .apiKey(apiKey).timeout(timeout).maxRetries(0);
                    if (!baseUrl.isBlank()) {
                        builder.baseUrl(baseUrl);
                    }
                    local = builder.build();
                    client = local;
                }
            }
        }
        return local;
    }
}
