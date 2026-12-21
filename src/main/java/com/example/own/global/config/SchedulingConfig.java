package com.example.own.global.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * @Scheduled를 켠다. Spring Boot는 스케줄링을 저절로 켜지 않아서, 이 설정이 없으면
 * 모집글 자동 마감·종료와 Outbox 재발행이 운영에서 한 번도 돌지 않는다.
 */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
