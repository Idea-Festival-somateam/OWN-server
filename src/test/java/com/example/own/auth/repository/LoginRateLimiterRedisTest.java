package com.example.own.auth.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

/** 로그인 속도 제한을 진짜 Redis에서 확인한다. 실행: Redis를 켜고 ./gradlew redisTest */
@Tag("redis")
class LoginRateLimiterRedisTest {

    static LettuceConnectionFactory connectionFactory;
    static StringRedisTemplate redis;

    final String ip = "test-" + UUID.randomUUID();
    final String otherIp = "test-" + UUID.randomUUID();
    final LoginRateLimiter limiter = new LoginRateLimiter(redis);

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
        redis.delete("auth:login-requests:" + ip);
        redis.delete("auth:login-requests:" + otherIp);
    }

    @Test
    void 같은_IP는_30번까지_되고_31번째부터_막히며_다른_IP는_상관없다() {
        for (int i = 1; i <= 30; i++) {
            assertThat(limiter.tryAcquire(ip)).as("%d번째", i).isTrue();
        }
        assertThat(limiter.tryAcquire(ip)).isFalse();
        assertThat(limiter.tryAcquire(otherIp)).isTrue();
    }

    @Test
    void 막힌_뒤에_계속_요청해도_풀리는_시각은_늦춰지지_않는다() {
        limiter.tryAcquire(ip);
        redis.expire("auth:login-requests:" + ip, java.time.Duration.ofSeconds(20));

        limiter.tryAcquire(ip);

        assertThat(redis.getExpire("auth:login-requests:" + ip)).isBetween(1L, 20L);
    }
}
