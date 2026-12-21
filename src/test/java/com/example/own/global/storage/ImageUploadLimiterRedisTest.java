package com.example.own.global.storage;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.own.global.config.ClockConfig;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

/** 사진 올리기 하루 30번 제한을 진짜 Redis에서 확인한다. 실행: Redis를 켜고 ./gradlew redisTest */
@Tag("redis")
class ImageUploadLimiterRedisTest {

    /** 한국 시간 2026-12-21 23:59:59 */
    static final Instant BEFORE_MIDNIGHT = Instant.parse("2026-12-21T14:59:59Z");
    static final Instant AFTER_MIDNIGHT = Instant.parse("2026-12-21T15:00:00Z");

    static LettuceConnectionFactory connectionFactory;
    static StringRedisTemplate redis;

    // 다른 테스트·실제 데이터와 겹치지 않게 큰 음수 ID를 쓴다
    final long userId = -ThreadLocalRandom.current().nextLong(1_000_000, Long.MAX_VALUE / 2);
    final long otherUserId = userId - 1;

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
        for (long id : new long[] {userId, otherUserId}) {
            redis.delete("image:uploads:" + id + ":2026-12-21");
            redis.delete("image:uploads:" + id + ":2026-12-22");
        }
    }

    @Test
    void 하루_30번까지_되고_31번째부터_막히며_다른_사용자는_상관없다() {
        ImageUploadLimiter limiter = limiterAt(BEFORE_MIDNIGHT);

        for (int i = 1; i <= 30; i++) {
            assertThat(limiter.tryAcquire(userId)).as("%d번째", i).isTrue();
        }
        assertThat(limiter.tryAcquire(userId)).isFalse();
        assertThat(limiter.tryAcquire(otherUserId)).isTrue();
    }

    @Test
    void 한국_시간_자정이_지나면_다시_센다() {
        ImageUploadLimiter today = limiterAt(BEFORE_MIDNIGHT);
        for (int i = 1; i <= 31; i++) {
            today.tryAcquire(userId);
        }
        assertThat(today.tryAcquire(userId)).isFalse();

        assertThat(limiterAt(AFTER_MIDNIGHT).tryAcquire(userId)).isTrue();
    }

    @Test
    void 키는_날짜별로_만들고_이틀_뒤에_지운다() {
        limiterAt(BEFORE_MIDNIGHT).tryAcquire(userId);

        String key = "image:uploads:" + userId + ":" + LocalDate.of(2026, 12, 21);
        assertThat(redis.opsForValue().get(key)).isEqualTo("1");
        assertThat(redis.getExpire(key)).isBetween(2 * 24 * 3600L - 10, 2 * 24 * 3600L);
    }

    private static ImageUploadLimiter limiterAt(Instant now) {
        return new ImageUploadLimiter(redis, Clock.fixed(now, ClockConfig.SEOUL));
    }
}
