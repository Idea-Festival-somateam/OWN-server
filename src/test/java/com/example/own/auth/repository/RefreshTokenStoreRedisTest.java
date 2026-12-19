package com.example.own.auth.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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

    private String familiesKey() {
        return "auth:refresh-families:" + userId;
    }
}
