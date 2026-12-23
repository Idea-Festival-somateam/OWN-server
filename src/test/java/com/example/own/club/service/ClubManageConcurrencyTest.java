package com.example.own.club.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.own.club.domain.ClubJoinType;
import com.example.own.club.domain.ClubRole;
import com.example.own.global.error.BusinessException;
import com.example.own.support.ClubRows;
import com.example.own.support.UserRows;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 넘기기, 강퇴, 해체, 가입이 동시에 와도 클럽장은 한 명이고 인원이 실제 멤버 수와 같으며, 해체한 클럽에 남는 줄이 없다.
 * 클래스에 @Transactional을 붙이지 않는다. 테스트 DB는 H2(MySQL 모드)라 락 동작이 MySQL과 다를 수 있다.
 */
@Tag("concurrency")
@SpringBootTest
class ClubManageConcurrencyTest {

    private static final int THREADS = 8;

    @Autowired
    ClubManageService manageService;

    @Autowired
    ClubJoinService joinService;

    @Autowired
    JdbcTemplate jdbc;

    final List<Long> users = new ArrayList<>();
    long leader;
    long clubId;

    @BeforeEach
    void setUp() {
        for (int i = 0; i <= THREADS; i++) {
            users.add(UserRows.insert(jdbc, "관리동시" + i));
        }
        leader = users.get(0);
        clubId = ClubRows.insert(jdbc, "동시관리클럽", leader, 20, ClubJoinType.INSTANT);
        users.stream().skip(1).forEach(user -> ClubRows.addMember(jdbc, clubId, user, ClubRole.MEMBER));
    }

    @AfterEach
    void tearDown() {
        jdbc.update("delete from outbox_event where type like 'club.%'");
        jdbc.update("delete from club_kicked_members where club_id = ?", clubId);
        jdbc.update("delete from club_members where club_id = ?", clubId);
        jdbc.update("delete from clubs where id = ?", clubId);
        users.forEach(user -> jdbc.update("delete from users where id = ?", user));
        users.clear();
    }

    @RepeatedTest(5)
    void 여러_사람에게_동시에_넘겨도_클럽장은_한_명이다() throws Exception {
        List<Callable<Object>> tasks = users.stream().skip(1)
                .<Callable<Object>>map(target -> () -> manageService.handOver(clubId, leader, target))
                .toList();

        assertThat(runTogether(tasks)).isEqualTo(1);
        assertThat(count("select count(*) from club_members where role = 'LEADER' and club_id = " + clubId))
                .isEqualTo(1);
    }

    @RepeatedTest(5)
    void 같은_사람을_동시에_강퇴해도_한_번만_빠진다() throws Exception {
        long target = users.get(1);
        List<Callable<Object>> tasks = new ArrayList<>();
        for (int i = 0; i < THREADS; i++) {
            tasks.add(() -> {
                manageService.kick(clubId, leader, target);
                return null;
            });
        }

        assertThat(runTogether(tasks)).isEqualTo(1);
        assertThat(count("select member_count from clubs where id = " + clubId)).isEqualTo(THREADS);
        assertThat(count("select count(*) from club_members where club_id = " + clubId)).isEqualTo(THREADS);
        assertThat(count("select count(*) from club_kicked_members where club_id = " + clubId)).isEqualTo(1);
    }

    @RepeatedTest(10)
    void 넘기기와_그_대상의_강퇴가_겹쳐도_클럽장은_한_명이고_인원이_맞다() throws Exception {
        long target = users.get(1);
        long another = users.get(2);
        jdbc.update("update club_members set role = 'STAFF' where club_id = ? and user_id = ?", clubId, another);

        // 넘기기가 먼저면 강퇴는 실패하고, 강퇴가 먼저면 넘기기가 실패한다
        assertThat(runTogether(List.of(
                () -> manageService.handOver(clubId, leader, target),
                () -> {
                    manageService.kick(clubId, another, target);
                    return null;
                }))).isEqualTo(1);
        assertThat(count("select count(*) from club_members where role = 'LEADER' and club_id = " + clubId))
                .isEqualTo(1);
        assertThat(count("select member_count from clubs where id = " + clubId))
                .isEqualTo(count("select count(*) from club_members where club_id = " + clubId));
    }

    @RepeatedTest(10)
    void 해체와_가입이_겹쳐도_없어진_클럽의_멤버가_남지_않는다() throws Exception {
        long joiner = UserRows.insert(jdbc, "해체중가입");
        users.add(joiner);

        runTogether(List.of(
                () -> joinService.join(clubId, joiner),
                () -> {
                    manageService.disband(clubId, leader);
                    return null;
                }));

        assertThat(count("select count(*) from clubs where id = " + clubId)).isZero();
        assertThat(count("select count(*) from club_members where club_id = " + clubId)).isZero();
    }

    /** @return 성공한 수. 실패는 모두 BusinessException이어야 한다. */
    private int runTogether(List<Callable<Object>> tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Throwable>> futures = new ArrayList<>();
        for (Callable<Object> task : tasks) {
            futures.add(pool.submit(() -> {
                start.await();
                try {
                    task.call();
                    return null;
                } catch (Throwable e) {
                    return e;
                }
            }));
        }
        start.countDown();
        int succeeded = 0;
        for (Future<Throwable> future : futures) {
            Throwable error = future.get(30, TimeUnit.SECONDS);
            if (error == null) {
                succeeded++;
            } else {
                assertThat(error).isInstanceOf(BusinessException.class);
            }
        }
        pool.shutdown();
        return succeeded;
    }

    private int count(String sql) {
        return jdbc.queryForObject(sql, Integer.class);
    }
}
