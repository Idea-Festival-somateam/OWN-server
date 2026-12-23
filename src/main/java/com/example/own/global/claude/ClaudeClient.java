package com.example.own.global.claude;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.core.RequestOptions;
import com.anthropic.errors.AnthropicException;
import com.anthropic.errors.AnthropicIoException;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.models.beta.AnthropicBeta;
import com.anthropic.models.beta.messages.BetaContentBlockParam;
import com.anthropic.models.beta.messages.BetaOutputConfig;
import com.anthropic.models.beta.messages.BetaStopReason;
import com.anthropic.models.beta.messages.BetaTextBlockParam;
import com.anthropic.models.beta.messages.MessageCreateParams;
import com.anthropic.models.beta.messages.StructuredMessage;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.Semaphore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Claude에게 한 번 묻고 정해진 모양의 답을 받는다. 키와 모델은 환경 변수(ANTHROPIC_API_KEY, CLAUDE_MODEL)로 받는다.
 * 키가 비어 있으면 부르지 않고 실패한다.
 *
 * <p>실패는 모두 {@link ClaudeUnavailableException}이다: 장애, 시간 초과, 사용량 제한, 거절, 잘린 답, 형식이 틀린 답.
 * 다시 부르지 않는다. 사용자가 기다리는 시간이 정한 시간을 넘지 않게 하기 위해서다.
 * 로그에는 실패 종류와 HTTP 상태만 남긴다. 보낸 글, 사진, 받은 답, 키는 남기지 않는다.
 *
 * <p>한꺼번에 {@code own.claude.max-concurrent}개까지만 부르고, 넘으면 기다리지 않고 실패한다. Claude가 느려졌을 때
 * 답을 기다리는 요청이 서버 스레드를 다 차지해 다른 API까지 멈추는 일을 막는다.
 *
 * <p>DB 트랜잭션 안에서 부르지 않는다. 답을 기다리는 동안 커넥션을 잡게 된다.
 */
@Component
public class ClaudeClient {

    private static final Logger log = LoggerFactory.getLogger(ClaudeClient.class);
    /** 생각하는 데 쓰는 토큰도 이 안에 든다 */
    private static final long MAX_TOKENS = 16_000;

    private final String model;
    private final AnthropicClient client;
    private final Semaphore slots;

    @Autowired
    ClaudeClient(@Value("${own.claude.api-key:}") String apiKey,
                 @Value("${own.claude.model:claude-opus-5-6}") String model,
                 @Value("${own.claude.max-concurrent:50}") int maxConcurrent) {
        this(apiKey, model, null, maxConcurrent);
    }

    /** @param baseUrl 테스트에서 가짜 서버를 가리킬 때 넣는다. null이면 실제 주소 */
    public ClaudeClient(String apiKey, String model, String baseUrl, int maxConcurrent) {
        this.model = model;
        this.slots = new Semaphore(maxConcurrent);
        if (apiKey.isBlank()) {
            log.warn("Claude API 키가 비어 있다. 댓글·채팅 검사 같은 AI 기능을 쓸 수 없다 (환경 변수 ANTHROPIC_API_KEY)");
            this.client = null;
            return;
        }
        AnthropicOkHttpClient.Builder builder = AnthropicOkHttpClient.builder().apiKey(apiKey).maxRetries(0);
        if (baseUrl != null) {
            builder.baseUrl(baseUrl);
        }
        this.client = builder.build();
    }

    /** 글만 보낸다. */
    public <T> T ask(String system, String user, Class<T> answerType, Duration timeout) {
        return ask(system, List.of(BetaContentBlockParam.ofText(BetaTextBlockParam.builder().text(user).build())),
                answerType, BetaOutputConfig.Effort.LOW, timeout);
    }

    /**
     * @param system     규칙. 사용자가 쓴 글을 넣지 않는다
     * @param content    보낼 글과 사진. 파일 보관 기능(Files API)은 쓰지 않는다 (PRD v2 BR-109)
     * @param answerType 답의 모양. 이 클래스에서 JSON 스키마를 만든다
     * @throws ClaudeUnavailableException 쓸 수 있는 답을 받지 못함
     */
    public <T> T ask(String system, List<BetaContentBlockParam> content, Class<T> answerType,
                     BetaOutputConfig.Effort effort, Duration timeout) {
        if (client == null) {
            throw new ClaudeUnavailableException("API 키가 없다");
        }
        if (!slots.tryAcquire()) {
            throw failed("한꺼번에 부를 수 있는 수를 넘었다");
        }
        try {
            StructuredMessage<T> message = client.beta().messages().create(MessageCreateParams.builder()
                            .model(model)
                            .maxTokens(MAX_TOKENS)
                            // 안전 장치가 잘못 거절하면 Anthropic의 다른 모델이 이어서 답한다
                            .addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01)
                            .fallbacksDefault()
                            .system(system)
                            .addUserMessageOfContentBlockParams(content)
                            .outputConfig(answerType, effort)
                            .build(),
                    RequestOptions.builder().timeout(timeout).build());
            BetaStopReason stopReason = message.stopReason().orElse(null);
            if (!BetaStopReason.END_TURN.equals(stopReason)) {
                throw failed("답을 끝내지 못했다 stopReason=" + stopReason);
            }
            return message.content().stream()
                    .flatMap(block -> block.text().stream())
                    .reduce((earlier, last) -> last)
                    .orElseThrow(() -> failed("답에 글이 없다"))
                    .text();
        } catch (AnthropicServiceException e) {
            throw failed("오류 응답 status=" + e.statusCode());
        } catch (AnthropicIoException e) {
            throw failed("연결 실패나 시간 초과");
        } catch (AnthropicException e) {
            // 형식이 틀린 답. 예외 메시지에 답의 내용이 들어 있을 수 있어 종류만 남긴다
            throw failed("답을 읽을 수 없다 " + e.getClass().getSimpleName());
        } finally {
            slots.release();
        }
    }

    private static ClaudeUnavailableException failed(String reason) {
        log.warn("Claude 호출 실패: {}", reason);
        return new ClaudeUnavailableException(reason);
    }
}
