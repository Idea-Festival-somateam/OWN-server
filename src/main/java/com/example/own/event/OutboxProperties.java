package com.example.own.event;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 다시 발행 설정. PRD 13장에 주기·횟수가 정해져 있지 않아 개발팀이 정한 기본값이다.
 * 기본: 10초마다 확인, 처음 발행 포함 최대 30번(약 5분). 바꾸려면 own.event.outbox.* 로 덮어쓴다.
 */
@ConfigurationProperties("own.event.outbox")
public record OutboxProperties(Duration retryInterval, Integer maxAttempts) {

    public OutboxProperties {
        retryInterval = retryInterval == null ? Duration.ofSeconds(10) : retryInterval;
        maxAttempts = maxAttempts == null ? 30 : maxAttempts;
    }
}
