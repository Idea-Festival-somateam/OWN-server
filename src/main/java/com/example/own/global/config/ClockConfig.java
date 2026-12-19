package com.example.own.global.config;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 서버 시간. 마감·종료·토큰 만료는 모두 이 Clock으로 판단한다 (PRD 10.3).
 * 코드에서 LocalDateTime.now()나 Instant.now()를 직접 부르지 않고 이 빈을 주입받는다. 테스트에서는 고정한 Clock을 넣는다.
 */
@Configuration
public class ClockConfig {

    public static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    /** API 응답에 넣는 시각. 예: 2026-12-13T14:00:00+09:00 */
    public static OffsetDateTime toSeoul(Instant instant) {
        return instant.atZone(SEOUL).toOffsetDateTime();
    }

    @Bean
    Clock clock() {
        return Clock.system(SEOUL);
    }
}
