package com.example.own.video.service;

import java.util.concurrent.ThreadPoolExecutor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * 영상 분석 전용 Executor. 기다리는 분석도 사진(최대 12MB)을 메모리에 들고 있어서 대기열을 짧게 둔다.
 * 넘치면 받지 않고 그 분석을 실패로 끝낸다. 서버를 끌 때는 기다리지 않는다. 남은 분석은 다시 켤 때 실패가 된다.
 */
@Configuration
class VideoExecutorConfig {

    static final String NAME = "videoAnalysisExecutor";

    @Bean(name = NAME, destroyMethod = "shutdown")
    ThreadPoolTaskExecutor videoAnalysisExecutor(@Value("${own.video.threads:4}") int threads,
                                                 @Value("${own.video.queue:12}") int queue) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setThreadNamePrefix("video-");
        executor.setCorePoolSize(threads);
        executor.setMaxPoolSize(threads);
        executor.setQueueCapacity(queue);
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        return executor;
    }
}
