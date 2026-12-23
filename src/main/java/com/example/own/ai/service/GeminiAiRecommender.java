package com.example.own.ai.service;

import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Gemini API(generateContent)로 후보 중에서 고른다 (PRD BR-24). 모델과 키는 환경 변수(GEMINI_MODEL, GEMINI_API_KEY)로 받는다.
 * 키는 요청 헤더(x-goog-api-key)로만 보내고 주소나 로그에 남기지 않는다. 키가 비어 있으면 호출하지 않고 AI_UNAVAILABLE이다.
 * 답은 JSON 스키마로 받는다. 사용 횟수 제한은 없고 대화 기록은 저장하지 않는다.
 * 재시도는 하지 않는다: 늦으면 사용자가 기다리는 시간이 늘기만 해서, 시간 안에 못 받으면 바로 알린다.
 *
 * <p>실패는 모두 BusinessException으로 바꿔서 던진다 (FR-AI-03). 조건 추천으로 대신하지 않는다 (BR-24).
 * <ul>
 *   <li>AI_TIMEOUT: 정한 시간 안에 답이 오지 않았다 (연결·응답 시간 초과, 408, 504)</li>
 *   <li>AI_UNAVAILABLE: 그 밖의 모든 실패. 장애(5xx), 사용량 제한(429), 키 오류(400·401·403), 연결 끊김,
 *       비어 있는 응답, JSON 형식 오류, 답이 잘림(MAX_TOKENS), 안전 장치가 막음(blockReason, SAFETY 등)</li>
 * </ul>
 * 로그에는 실패 종류와 HTTP 상태만 남긴다. 요청·응답 내용(사용자의 말, 모집글)과 키는 남기지 않는다.
 */
@Component
public class GeminiAiRecommender implements AiRecommender {

    private static final Logger log = LoggerFactory.getLogger(GeminiAiRecommender.class);

    static final String DEFAULT_BASE_URL = "https://generativelanguage.googleapis.com";
    /** 추천 5개와 이유, 안내 문장이 들어가기에 넉넉하다. 생각 토큰도 이 안에 든다 */
    static final int MAX_OUTPUT_TOKENS = 8192;

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final String apiKey;
    private final String model;
    private final Duration timeout;
    private final Clock clock;
    private final String baseUrl;
    private final HttpClient http;

    @Autowired
    GeminiAiRecommender(@Value("${own.ai.api-key:}") String apiKey,
                        @Value("${own.ai.model:gemini-3.8-flash}") String model,
                        @Value("${own.ai.timeout:30s}") Duration timeout,
                        Clock clock) {
        this(apiKey, model, timeout, clock, DEFAULT_BASE_URL);
    }

    /** @param baseUrl 테스트에서 가짜 서버를 가리킬 때 바꾼다 */
    GeminiAiRecommender(String apiKey, String model, Duration timeout, Clock clock, String baseUrl) {
        this.apiKey = apiKey;
        this.model = model;
        this.timeout = timeout;
        this.clock = clock;
        this.baseUrl = baseUrl;
        this.http = HttpClient.newBuilder()
                .connectTimeout(timeout.compareTo(Duration.ofSeconds(10)) < 0 ? timeout : Duration.ofSeconds(10))
                .build();
        if (apiKey.isBlank()) {
            log.warn("Gemini API 키가 비어 있다. AI 챗봇 추천을 쓸 수 없다 (환경 변수 GEMINI_API_KEY)");
        }
    }

    @Override
    public Selection choose(String message, List<Candidate> candidates) {
        if (apiKey.isBlank()) {
            throw new BusinessException(ErrorCode.AI_UNAVAILABLE);
        }
        try {
            return parse(send(requestBody(message, candidates)));
        } catch (BusinessException e) {
            throw e;
        } catch (RuntimeException e) {
            log.error("AI 추천 중 예상하지 못한 오류 ({})", e.getClass().getName());
            throw new BusinessException(ErrorCode.AI_UNAVAILABLE);
        }
    }

    private String requestBody(String message, List<Candidate> candidates) {
        Map<String, Object> schema = Map.of(
                "type", "OBJECT",
                "properties", Map.of(
                        "reply", Map.of("type", "STRING"),
                        "recommendations", Map.of("type", "ARRAY", "items", Map.of(
                                "type", "OBJECT",
                                "properties", Map.of(
                                        "postId", Map.of("type", "INTEGER"),
                                        "reason", Map.of("type", "STRING")),
                                "required", List.of("postId", "reason")))),
                "required", List.of("reply", "recommendations"));
        Map<String, Object> body = Map.of(
                "systemInstruction", Map.of("parts", List.of(Map.of("text", AiPrompt.SYSTEM))),
                "contents", List.of(Map.of("role", "user",
                        "parts", List.of(Map.of("text", AiPrompt.user(message, candidates, clock.instant()))))),
                "generationConfig", Map.of(
                        "responseMimeType", "application/json",
                        "responseSchema", schema,
                        "maxOutputTokens", MAX_OUTPUT_TOKENS));
        return JSON.writeValueAsString(body);
    }

    private String send(String body) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/v1beta/models/" + model + ":generateContent"))
                .timeout(timeout)
                .header("Content-Type", "application/json")
                .header("x-goog-api-key", apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();
        CompletableFuture<HttpResponse<String>> future = http.sendAsync(request,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        HttpResponse<String> response;
        try {
            // 응답을 다 받을 때까지 전체 시간으로 센다
            response = future.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            future.cancel(true);
            log.warn("Gemini 응답 시간 초과");
            throw new BusinessException(ErrorCode.AI_TIMEOUT);
        } catch (InterruptedException e) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            throw new BusinessException(ErrorCode.AI_UNAVAILABLE);
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof HttpTimeoutException) { // 연결 시간 초과도 여기에 든다
                log.warn("Gemini 응답 시간 초과 ({})", cause.getClass().getSimpleName());
                throw new BusinessException(ErrorCode.AI_TIMEOUT);
            }
            log.warn("Gemini 호출 실패 ({})", cause == null ? "unknown" : cause.getClass().getSimpleName());
            throw new BusinessException(ErrorCode.AI_UNAVAILABLE);
        }
        int status = response.statusCode();
        if (status == 408 || status == 504) {
            log.warn("Gemini 오류 status={}", status);
            throw new BusinessException(ErrorCode.AI_TIMEOUT);
        }
        if (status / 100 != 2) {
            log.warn("Gemini 오류 status={}", status);
            throw new BusinessException(ErrorCode.AI_UNAVAILABLE);
        }
        return response.body();
    }

    /** 응답에서 답을 꺼낸다. 막히거나 잘렸거나 형식이 틀리면 AI_UNAVAILABLE이다. */
    private Selection parse(String responseBody) {
        try {
            JsonNode root = JSON.readTree(responseBody);
            String blockReason = root.path("promptFeedback").path("blockReason").asString("");
            if (!blockReason.isEmpty()) {
                log.warn("Gemini가 요청을 막았다 (blockReason={})", blockReason);
                throw new BusinessException(ErrorCode.AI_UNAVAILABLE);
            }
            JsonNode candidate = root.path("candidates").path(0);
            String finishReason = candidate.path("finishReason").asString("");
            if (!finishReason.isEmpty() && !finishReason.equals("STOP")) {
                log.warn("Gemini 답이 끝까지 오지 않았다 (finishReason={})", finishReason);
                throw new BusinessException(ErrorCode.AI_UNAVAILABLE);
            }
            StringBuilder text = new StringBuilder();
            for (JsonNode part : candidate.path("content").path("parts")) {
                if (!part.path("thought").asBoolean(false)) {
                    text.append(part.path("text").asString(""));
                }
            }
            if (text.toString().isBlank()) {
                log.warn("Gemini 응답에 글이 없다");
                throw new BusinessException(ErrorCode.AI_UNAVAILABLE);
            }
            JsonNode output = JSON.readTree(text.toString());
            JsonNode reply = output.path("reply");
            JsonNode recommendations = output.path("recommendations");
            if (!reply.isString() || !recommendations.isArray()) {
                log.warn("Gemini 응답 형식이 계약과 다르다");
                throw new BusinessException(ErrorCode.AI_UNAVAILABLE);
            }
            List<Pick> picks = new ArrayList<>();
            for (JsonNode item : recommendations) {
                if (item.path("postId").isIntegralNumber() && item.path("reason").isString()) {
                    picks.add(new Pick(item.path("postId").asLong(), item.path("reason").asString()));
                } else {
                    log.warn("Gemini 추천 한 건의 형식이 틀려 버렸다");
                }
            }
            return new Selection(reply.asString(), picks);
        } catch (BusinessException e) {
            throw e;
        } catch (RuntimeException e) { // JSON을 읽을 수 없음 (JacksonException 포함)
            log.warn("Gemini 응답을 읽을 수 없다 ({})", e.getClass().getSimpleName());
            throw new BusinessException(ErrorCode.AI_UNAVAILABLE);
        }
    }
}
