package com.example.own.notification.service;

import java.util.concurrent.ThreadPoolExecutor;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * 알림 만들기 전용 Executor. 요청 스레드가 본 작업의 DB 커넥션을 쥔 채 알림용 커넥션을 또 기다리면, 요청이 몰릴 때
 * 커넥션 풀이 서로 기다리며 멈춘다. 그래서 알림은 다른 스레드에서 만든다.
 * 스레드를 하나만 둬서 들어온 순서대로 만들고(목록이 id 순서다), send로 만드는 알림이 쓰는 커넥션도 많아야 하나다.
 */
@Configuration
class NotificationExecutorConfig {

    static final String NAME = "notificationExecutor";

    @Bean(name = NAME, destroyMethod = "shutdown")
    ThreadPoolTaskExecutor notificationExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setThreadNamePrefix("notification-");
        executor.setCorePoolSize(1);
        executor.setMaxPoolSize(1);
        executor.setQueueCapacity(10_000);
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(5);
        return executor;
    }
}
