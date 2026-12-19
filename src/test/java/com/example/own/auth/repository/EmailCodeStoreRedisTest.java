package com.example.own.auth.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.own.auth.repository.EmailCodeStore.IssueResult;
import com.example.own.auth.repository.EmailCodeStore.VerifyResult;
import com.example.own.auth.repository.EmailCodeStore.VerifyStatus;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * 인증코드 Lua 스크립트를 진짜 Redis에서 확인한다 (PRD BR-14).
 * 실행: Redis를 켜고 ./gradlew redisTest. 테스트마다 새 이메일을 쓰고 끝나면 그 키만 지운다.
 */
@Tag("redis")
class EmailCodeStoreRedisTest {

    static final Instant NOW = Instant.parse("2026-12-02T14:05:00Z");

    static LettuceConnectionFactory connectionFactory;
    static StringRedisTemplate redis;

    final String email = UUID.randomUUID() + "@example.com";
    final String token = "evt_" + UUID.randomUUID();
    final EmailCodeStore store = new EmailCodeStore(redis);

    @BeforeAll
    static void connect() {
        String host = System.getenv().getOrDefault("REDIS_HOST", "localhost");
        int port = Integer.parseInt(System.getenv().getOrDefault("REDIS_PORT", "6379"));
        connectionFactory = new LettuceConnectionFactory(host, port);
        connectionFactory.afterPropertiesSet();
        connectionFactory.start();
        redis = new StringRedisTemplate(connectionFactory);
    }

    @AfterAll
    static void disconnect() {
        connectionFactory.destroy();
    }

    @AfterEach
    void cleanUp() {
        redis.delete(List.of(codeKey(), sendsKey(), tokenKey()));
    }

    @Test
    void 재발송은_1분이_되기_전에는_막고_1분부터_된다() {
        assertThat(store.issue(email, "111111", NOW)).isEqualTo(IssueResult.ISSUED);
        assertThat(store.issue(email, "222222", NOW.plusSeconds(59))).isEqualTo(IssueResult.TOO_SOON);
        assertThat(store.issue(email, "222222", NOW.plusSeconds(60))).isEqualTo(IssueResult.ISSUED);
    }

    @Test
    void 막힌_재발송은_이전_코드를_바꾸지_않는다() {
        store.issue(email, "111111", NOW);
        store.issue(email, "222222", NOW.plusSeconds(30));

        assertThat(verify("111111", NOW.plusSeconds(31)).status()).isEqualTo(VerifyStatus.VERIFIED);
    }

    @Test
    void 새_코드를_보내면_이전_코드는_틀린_코드가_되고_횟수는_처음부터_센다() {
        store.issue(email, "111111", NOW);
        verify("000000", NOW);
        store.issue(email, "222222", NOW.plusSeconds(60));

        assertThat(verify("111111", NOW.plusSeconds(61))).isEqualTo(new VerifyResult(VerifyStatus.MISMATCH, 4));
        assertThat(verify("222222", NOW.plusSeconds(62)).status()).isEqualTo(VerifyStatus.VERIFIED);
    }

    @Test
    void 한_시간에_다섯_번까지_보내고_첫_발송에서_한_시간이_지나면_다시_된다() {
        for (int i = 0; i < 5; i++) {
            assertThat(store.issue(email, "111111", NOW.plus(Duration.ofMinutes(i)))).isEqualTo(IssueResult.ISSUED);
        }
        assertThat(store.issue(email, "111111", NOW.plus(Duration.ofMinutes(5)))).isEqualTo(IssueResult.RATE_LIMITED);
        assertThat(store.issue(email, "111111", NOW.plusSeconds(3599))).isEqualTo(IssueResult.RATE_LIMITED);
        assertThat(store.issue(email, "111111", NOW.plusSeconds(3600))).isEqualTo(IssueResult.ISSUED);
    }

    @Test
    void 코드는_5분이_되는_순간_만료된다() {
        store.issue(email, "111111", NOW);

        assertThat(verify("111111", NOW.plusSeconds(300)).status()).isEqualTo(VerifyStatus.EXPIRED);
        assertThat(verify("111111", NOW.plusSeconds(299)).status()).isEqualTo(VerifyStatus.VERIFIED);
    }

    @Test
    void 코드를_받은_적이_없으면_EXPIRED() {
        assertThat(verify("111111", NOW).status()).isEqualTo(VerifyStatus.EXPIRED);
    }

    @Test
    void 남은_횟수가_4부터_줄고_다섯_번째에_막히며_그_뒤에는_맞는_코드도_안_된다() {
        store.issue(email, "111111", NOW);

        for (int remaining = 4; remaining >= 1; remaining--) {
            assertThat(verify("000000", NOW)).isEqualTo(new VerifyResult(VerifyStatus.MISMATCH, remaining));
        }
        assertThat(verify("000000", NOW).status()).isEqualTo(VerifyStatus.ATTEMPTS_EXCEEDED);
        assertThat(verify("111111", NOW).status()).isEqualTo(VerifyStatus.ATTEMPTS_EXCEEDED);
        assertThat(redis.hasKey(tokenKey())).isFalse();
    }

    @Test
    void 인증하면_토큰에_이메일을_30분_동안_저장하고_같은_코드는_다시_못_쓴다() {
        store.issue(email, "111111", NOW);

        assertThat(verify("111111", NOW).status()).isEqualTo(VerifyStatus.VERIFIED);

        assertThat(redis.opsForValue().get(tokenKey())).isEqualTo(email);
        assertThat(redis.getExpire(tokenKey())).isBetween(1790L, 1800L);
        assertThat(verify("111111", NOW).status()).isEqualTo(VerifyStatus.EXPIRED);
    }

    @Test
    void 저장한_값은_모두_만료_시간이_있다() {
        store.issue(email, "111111", NOW);

        assertThat(redis.getExpire(codeKey())).isBetween(290L, 300L);
        assertThat(redis.getExpire(sendsKey())).isBetween(3590L, 3600L);
    }

    @Test
    void 발송을_되돌리면_코드가_없어지고_바로_다시_보낼_수_있다() {
        store.issue(email, "111111", NOW);

        store.cancelIssue(email, "111111", NOW);

        assertThat(verify("111111", NOW).status()).isEqualTo(VerifyStatus.EXPIRED);
        assertThat(store.issue(email, "222222", NOW.plusSeconds(1))).isEqualTo(IssueResult.ISSUED);
    }

    @Test
    void 늦게_온_되돌리기는_그_사이에_보낸_새_코드를_지우지_않는다() {
        store.issue(email, "111111", NOW);
        store.issue(email, "222222", NOW.plusSeconds(60));

        store.cancelIssue(email, "111111", NOW);

        assertThat(verify("222222", NOW.plusSeconds(61)).status()).isEqualTo(VerifyStatus.VERIFIED);
    }

    @Test
    void 동시에_요청해도_코드는_한_번만_보낸다() throws Exception {
        List<IssueResult> results = runTogether(20, () -> store.issue(email, "111111", NOW));

        assertThat(Collections.frequency(results, IssueResult.ISSUED)).isEqualTo(1);
        assertThat(Collections.frequency(results, IssueResult.TOO_SOON)).isEqualTo(19);
    }

    @Test
    void 동시에_틀려도_다섯_번을_넘게_확인해_주지_않는다() throws Exception {
        store.issue(email, "111111", NOW);

        List<VerifyStatus> results = runTogether(20, () -> verify("000000", NOW).status());

        assertThat(Collections.frequency(results, VerifyStatus.MISMATCH)).isEqualTo(4);
        assertThat(Collections.frequency(results, VerifyStatus.ATTEMPTS_EXCEEDED)).isEqualTo(16);
    }

    private VerifyResult verify(String code, Instant now) {
        return store.verify(email, code, token, now);
    }

    private static <T> List<T> runTogether(int count, Callable<T> call) throws Exception {
        try (ExecutorService executor = Executors.newFixedThreadPool(count)) {
            List<T> results = new ArrayList<>();
            for (Future<T> future : executor.invokeAll(Collections.nCopies(count, call))) {
                results.add(future.get());
            }
            return results;
        }
    }

    private String codeKey() {
        return "auth:email-code:" + email;
    }

    private String sendsKey() {
        return "auth:email-code-sends:" + email;
    }

    private String tokenKey() {
        return "auth:email-verification:" + token;
    }
}
