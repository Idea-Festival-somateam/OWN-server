package com.example.own.event;

import java.util.concurrent.ThreadPoolExecutor;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/** 커밋 뒤 이벤트 발행 전용 Executor. 요청 스레드와 DB 커넥션을 Redis 지연에서 떼어 놓는다. */
@Configuration
class EventExecutorConfig {

    static final String NAME = "eventPublishExecutor";

    @Bean(name = NAME, destroyMethod = "shutdown")
    ThreadPoolTaskExecutor eventPublishExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setThreadNamePrefix("event-publish-");
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(1000);
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(5);
        return executor;
    }
}
