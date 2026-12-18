package com.example.own.global.config;

import java.time.Clock;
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

    @Bean
    Clock clock() {
        return Clock.system(SEOUL);
    }
}
