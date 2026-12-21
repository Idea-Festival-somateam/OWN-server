package com.example.own.auth.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.own.auth.repository.RefreshTokenStore.RotateResult;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

/** Refresh 토큰 기록을 진짜 Redis에서 확인한다. 실행: Redis를 켜고 ./gradlew redisTest */
@Tag("redis")
class RefreshTokenStoreRedisTest {

    static final Instant NOW = Instant.parse("2026-12-02T14:05:00Z");
    static final Duration TTL = Duration.ofDays(14);

    static LettuceConnectionFactory connectionFactory;
    static StringRedisTemplate redis;

    final long userId = ThreadLocalRandom.current().nextLong(1_000_000_000_000L, Long.MAX_VALUE);
    final List<String> otherJtis = new ArrayList<>();
    final String jti = UUID.randomUUID().toString();
    final String family = UUID.randomUUID().toString();
    final String nextJti = UUID.randomUUID().toString();
    final String nextFamily = UUID.randomUUID().toString();
    final RefreshTokenStore store = new RefreshTokenStore(redis);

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
        redis.delete(List.of("auth:refresh-token:" + jti, "auth:refresh-token:" + nextJti,
                "auth:refresh-family:" + family, "auth:refresh-family:" + nextFamily, familiesKey()));
        otherJtis.forEach(other -> redis.delete("auth:refresh-token:" + other));
    }

    @Test
    void 토큰과_묶음을_기록하고_모두_14일_뒤에_지워지게_한다() {
        store.saveNewFamily(userId, jti, family, NOW, NOW.plus(TTL));

        assertThat(redis.opsForHash().entries("auth:refresh-token:" + jti))
                .isEqualTo(Map.of("userId", String.valueOf(userId), "family", family));
        assertThat(redis.opsForValue().get("auth:refresh-family:" + family)).isEqualTo(String.valueOf(userId));
        assertThat(redis.opsForZSet().range(familiesKey(), 0, -1)).containsExactly(family);
        for (String key : List.of("auth:refresh-token:" + jti, "auth:refresh-family:" + family, familiesKey())) {
            assertThat(redis.getExpire(key)).isBetween(TTL.toSeconds() - 10, TTL.toSeconds());
        }
    }

    @Test
    void 다른_기기로_로그인하면_묶음이_더해지고_만료된_묶음은_목록에서_빠진다() {
        store.saveNewFamily(userId, jti, family, NOW, NOW.plus(TTL));
        store.saveNewFamily(userId, nextJti, nextFamily, NOW.plusSeconds(1), NOW.plusSeconds(1).plus(TTL));
        assertThat(redis.opsForZSet().range(familiesKey(), 0, -1)).containsExactly(family, nextFamily);

        Instant firstExpired = NOW.plus(TTL);
        store.saveNewFamily(userId, nextJti, nextFamily, firstExpired, firstExpired.plus(TTL));
        assertThat(redis.opsForZSet().range(familiesKey(), 0, -1)).containsExactly(nextFamily);
    }

    @Test
    void 처음_쓰면_새_토큰으로_바뀌고_쓴_기록은_원래_만료까지_남는다() {
        store.saveNewFamily(userId, jti, family, NOW, NOW.plus(TTL));
        redis.expire("auth:refresh-token:" + jti, Duration.ofDays(3));

        assertThat(rotate(jti, nextJti, NOW.plusSeconds(60))).isEqualTo(RotateResult.ROTATED);

        assertThat(redis.opsForHash().get("auth:refresh-token:" + jti, "usedAt"))
                .isEqualTo(String.valueOf(NOW.plusSeconds(60).toEpochMilli()));
        assertThat(redis.getExpire("auth:refresh-token:" + jti)).isLessThanOrEqualTo(Duration.ofDays(3).toSeconds());
        assertThat(redis.opsForHash().entries("auth:refresh-token:" + nextJti))
                .isEqualTo(Map.of("userId", String.valueOf(userId), "family", family));
        assertThat(rotate(nextJti, otherJti(), NOW.plusSeconds(120))).isEqualTo(RotateResult.ROTATED);
    }

    @Test
    void 기록에_없는_토큰은_NOT_FOUND이고_아무것도_만들지_않는다() {
        assertThat(rotate(jti, nextJti, NOW)).isEqualTo(RotateResult.NOT_FOUND);
        assertThat(redis.hasKey("auth:refresh-token:" + nextJti)).isFalse();
        assertThat(redis.hasKey("auth:refresh-family:" + family)).isFalse();
    }

    @Test
    void 쓴_지_10초까지는_그_묶음만_폐기하고_다른_기기는_그대로다() {
        loginOnTwoDevices();
        rotate(jti, nextJti, NOW);

        assertThat(rotate(jti, otherJti(), NOW.plusSeconds(10))).isEqualTo(RotateResult.RETRIED);

        assertThat(rotate(nextJti, otherJti(), NOW.plusSeconds(11))).isEqualTo(RotateResult.NOT_FOUND);
        assertThat(redis.hasKey("auth:refresh-family:" + nextFamily)).isTrue();
        assertThat(redis.opsForZSet().range(familiesKey(), 0, -1)).containsExactly(nextFamily);
    }

    @Test
    void 쓴_지_10초가_넘으면_그_사용자의_묶음을_모두_폐기한다() {
        loginOnTwoDevices();
        rotate(jti, nextJti, NOW);

        assertThat(rotate(jti, otherJti(), NOW.plusMillis(10_001))).isEqualTo(RotateResult.REUSED);

        assertThat(redis.hasKey("auth:refresh-family:" + family)).isFalse();
        assertThat(redis.hasKey("auth:refresh-family:" + nextFamily)).isFalse();
        assertThat(redis.hasKey(familiesKey())).isFalse();
        assertThat(rotate(nextJti, otherJti(), NOW.plusSeconds(11))).isEqualTo(RotateResult.NOT_FOUND);
    }

    @Test
    void 이미_폐기된_묶음의_쓴_토큰이_와도_다른_기기를_끊지_않는다() {
        loginOnTwoDevices();
        rotate(jti, nextJti, NOW);
        rotate(jti, otherJti(), NOW.plusSeconds(1));

        assertThat(rotate(jti, otherJti(), NOW.plusSeconds(60))).isEqualTo(RotateResult.NOT_FOUND);
        assertThat(redis.hasKey("auth:refresh-family:" + nextFamily)).isTrue();
    }

    @Test
    void 묶음을_폐기하면_그_기기의_토큰만_못_쓰고_두_번_폐기해도_괜찮다() {
        loginOnTwoDevices();
        rotate(jti, nextJti, NOW);

        store.revokeFamily(userId, family);
        store.revokeFamily(userId, family);

        assertThat(rotate(nextJti, otherJti(), NOW.plusSeconds(1))).isEqualTo(RotateResult.NOT_FOUND);
        assertThat(rotate(jti, otherJti(), NOW.plusSeconds(60))).isEqualTo(RotateResult.NOT_FOUND);
        assertThat(redis.hasKey("auth:refresh-family:" + nextFamily)).isTrue();
        assertThat(redis.opsForZSet().range(familiesKey(), 0, -1)).containsExactly(nextFamily);
    }

    @Test
    void 같은_토큰으로_동시에_와도_하나만_성공한다() throws Exception {
        store.saveNewFamily(userId, jti, family, NOW, NOW.plus(TTL));

        List<RotateResult> results = new ArrayList<>();
        try (ExecutorService executor = Executors.newFixedThreadPool(20)) {
            Callable<RotateResult> call = () -> rotate(jti, nextJti, NOW);
            for (Future<RotateResult> future : executor.invokeAll(Collections.nCopies(20, call))) {
                results.add(future.get());
            }
        }

        assertThat(Collections.frequency(results, RotateResult.ROTATED)).isEqualTo(1);
        assertThat(Collections.frequency(results, RotateResult.RETRIED)).isEqualTo(1);
        assertThat(Collections.frequency(results, RotateResult.NOT_FOUND)).isEqualTo(18);
    }

    private String otherJti() {
        String other = UUID.randomUUID().toString();
        otherJtis.add(other);
        return other;
    }

    private void loginOnTwoDevices() {
        store.saveNewFamily(userId, jti, family, NOW, NOW.plus(TTL));
        store.saveNewFamily(userId, otherJti(), nextFamily, NOW, NOW.plus(TTL));
    }

    private RotateResult rotate(String usedJti, String newJti, Instant now) {
        return store.rotate(userId, family, usedJti, newJti, now, now.plus(TTL));
    }

    private String familiesKey() {
        return "auth:refresh-families:" + userId;
    }
}
