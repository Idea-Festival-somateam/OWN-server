package com.example.own.follow.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.own.support.UserRows;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * 팔로워·팔로잉 목록의 쿼리 수가 항목 수만큼 늘지 않는지 본다 (이슈 #28).
 * 사람·isFollowing을 항목마다 따로 읽으면 20명 페이지에서 쿼리가 20개 넘게 늘어난다.
 */
@SpringBootTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@Transactional
class FollowListQueryCountTest {

    @Autowired
    FollowListService followListService;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    EntityManagerFactory entityManagerFactory;

    Statistics statistics;
    long viewerId;
    long targetId;

    @BeforeEach
    void setUp() {
        statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        viewerId = UserRows.insert(jdbc, "viewer@example.com", "구경꾼");
        targetId = UserRows.insert(jdbc, "target@example.com", "셔틀콕");
        long blocked = UserRows.insert(jdbc, "blocked@example.com", "차단함");
        jdbc.update("insert into blocks (blocker_id, blocked_id, blocked_at) values (?, ?, '2026-12-21 00:00:00')",
                viewerId, blocked);
        for (int i = 0; i < 20; i++) {
            long id = UserRows.insert(jdbc, "u" + i + "@example.com", "사람" + i);
            follow(id, targetId);
            follow(targetId, id);
            if (i % 2 == 0) {
                follow(viewerId, id);
            }
        }
    }

    @Test
    void 팔로워_목록은_1명이든_20명이든_쿼리_수가_같다() {
        long one = queries(() -> followListService.followers(viewerId, targetId, null, 1));
        long twenty = queries(() -> followListService.followers(viewerId, targetId, null, 20));

        assertThat(twenty).isEqualTo(one);
    }

    @Test
    void 팔로잉_목록은_1명이든_20명이든_쿼리_수가_같다() {
        long one = queries(() -> followListService.followings(viewerId, targetId, null, 1));
        long twenty = queries(() -> followListService.followings(viewerId, targetId, null, 20));

        assertThat(twenty).isEqualTo(one);
    }

    private long queries(Runnable call) {
        statistics.clear();
        call.run();
        return statistics.getPrepareStatementCount();
    }

    private void follow(long follower, long followee) {
        jdbc.update("insert into follows (follower_id, followee_id, followed_at) values (?, ?, '2026-12-21 00:00:00')",
                follower, followee);
    }
}
