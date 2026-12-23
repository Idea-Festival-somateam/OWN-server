package com.example.own.video.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.own.support.UserRows;
import com.example.own.video.domain.VideoMotion;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/** 첫 분석 요청이 겹쳐도 모두 시작되고 동의 기록은 하나인지 본다 (PRD v2 BR-109). 테스트 DB는 H2(MySQL 모드)다. */
@Tag("concurrency")
@SpringBootTest
class VideoConsentConcurrencyTest {

    @Autowired
    VideoAnalysisRecords records;

    @Autowired
    JdbcTemplate jdbc;

    long user;

    @AfterEach
    void cleanUp() {
        jdbc.update("delete from video_analyses where user_id = ?", user);
        jdbc.update("delete from video_consents where user_id = ?", user);
        jdbc.update("delete from users where id = ?", user);
    }

    @RepeatedTest(5)
    void 첫_요청이_겹쳐도_동의는_한_번만_남는다() throws Exception {
        user = UserRows.insert(jdbc, UUID.randomUUID().toString().substring(0, 8));
        ExecutorService pool = Executors.newFixedThreadPool(6);
        try {
            CountDownLatch start = new CountDownLatch(1);
            List<Future<Long>> futures = new ArrayList<>();
            for (int i = 0; i < 6; i++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return records.start(user, VideoMotion.TENNIS_SERVE).getId();
                }));
            }
            start.countDown();
            List<Long> ids = new ArrayList<>();
            for (Future<Long> future : futures) {
                ids.add(future.get(30, TimeUnit.SECONDS));
            }
            assertThat(ids).doesNotHaveDuplicates().hasSize(6);
        } finally {
            pool.shutdownNow();
        }
        assertThat(jdbc.queryForObject("select count(*) from video_consents where user_id = ?", Integer.class, user))
                .isEqualTo(1);
    }
}
