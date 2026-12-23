package com.example.own.club.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.own.club.domain.ClubJoinRequest;
import com.example.own.club.domain.ClubJoinType;
import com.example.own.club.domain.ClubRole;
import com.example.own.club.dto.ClubJoinResponse;
import com.example.own.club.dto.ClubUpdateRequest;
import com.example.own.club.repository.ClubJoinRequestRepository;
import com.example.own.event.RedisEventSender;
import com.example.own.global.error.BusinessException;
import com.example.own.support.ClubRows;
import com.example.own.support.UserRows;
import java.time.Instant;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * 클럽 가입·승인·나가기 동시성 (PRD v2 BR-33, 이슈 #133 완료 조건). 클럽 행 잠금이 정원과 신청 상태를 지키는지 본다.
 *
 * <p>서비스를 직접 부르고 @Transactional을 붙이지 않는다(스레드마다 트랜잭션이 따로여야 한다). 결과는 DB를 직접 세어 확인한다.
 * 테스트 DB는 H2(MySQL 모드)라서 락 동작이 MySQL과 다를 수 있다. ./gradlew concurrencyTest 로만 돈다.
 */
@Tag("concurrency")
@SpringBootTest
class ClubJoinConcurrencyTest {

    private static final int THREADS = 8;
    private static final String OK = "OK";
    private static final String CREATED = "CREATED";

    @Autowired
    ClubJoinService joinService;

    @Autowired
    ClubLeaveService leaveService;

    @Autowired
    ClubJoinRequestService requestService;

    @Autowired
    ClubJoinRequestExpiry expiry;

    @Autowired
    ClubEditService editService;

    @Autowired
    ClubJoinRequestRepository joinRequests;

    @Autowired
    JdbcTemplate jdbc;

    /** Redis로는 보내지 않고 Outbox에 남은 것만 센다 */
    @MockitoBean
    RedisEventSender sender;

    final List<Long> userIds = new ArrayList<>();
    long leaderId;
    long clubId;

    @BeforeEach
    void setUp() {
        jdbc.update("delete from outbox_event where type like 'club.%'");
        leaderId = newUser();
    }

    @AfterEach
    void tearDown() {
        jdbc.update("delete from outbox_event where type like 'club.%'");
        jdbc.update("delete from club_join_requests");
        jdbc.update("delete from club_members");
        jdbc.update("delete from clubs");
        for (long id : userIds) {
            jdbc.update("delete from users where id = ?", id);
        }
        userIds.clear();
    }

    private long newUser() {
        long id = UserRows.insert(jdbc, "동시" + userIds.size());
        userIds.add(id);
        return id;
    }

    private void club(int capacity, ClubJoinType joinType) {
        clubId = ClubRows.insert(jdbc, "동시 클럽", leaderId, capacity, joinType);
    }

    private long request(long userId) {
        return joinRequests.saveAndFlush(ClubJoinRequest.create(clubId, userId, Instant.now())).getId();
    }

    private int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    /** 저장된 인원과 멤버 줄 수가 같고 정원 이하인지 보고, 그 인원을 준다. */
    private int memberCount() {
        int members = count("select count(*) from club_members where club_id = ?", clubId);
        assertThat(count("select member_count from clubs where id = ?", clubId)).isEqualTo(members);
        assertThat(members).isLessThanOrEqualTo(count("select capacity from clubs where id = ?", clubId));
        return members;
    }

    private int events(String type) {
        return count("select count(*) from outbox_event where type = ?", type);
    }

    private int requests(String status) {
        return count("select count(*) from club_join_requests where club_id = ? and status = ?", clubId, status);
    }

    private String join(long userId) {
        ClubJoinResponse.Outcome outcome = joinService.join(clubId, userId);
        return outcome.created() ? CREATED : OK;
    }

    @RepeatedTest(5)
    void 마지막_한_자리에_여러_명이_동시에_가입해도_한_명만_들어간다() throws Exception {
        club(2, ClubJoinType.INSTANT);
        List<Callable<String>> tasks = new ArrayList<>();
        for (int i = 0; i < THREADS; i++) {
            long userId = newUser();
            tasks.add(() -> join(userId));
        }

        List<String> results = runTogether(tasks);

        assertThat(results).filteredOn(CREATED::equals).hasSize(1);
        assertThat(results).filteredOn(result -> !CREATED.equals(result)).containsOnly("CLUB_FULL");
        assertThat(memberCount()).isEqualTo(2);
        assertThat(events("club.joined")).isEqualTo(1);
    }

    @RepeatedTest(5)
    void 같은_사람이_동시에_여러_번_가입해도_한_번만_들어간다() throws Exception {
        club(30, ClubJoinType.INSTANT);
        long userId = newUser();

        List<String> results = runTogether(same(() -> join(userId)));

        assertThat(results).filteredOn(CREATED::equals).hasSize(1);
        assertThat(results).filteredOn(result -> !CREATED.equals(result)).containsOnly(OK);
        assertThat(memberCount()).isEqualTo(2);
        assertThat(events("club.joined")).isEqualTo(1);
    }

    @RepeatedTest(5)
    void 같은_사람이_동시에_여러_번_신청해도_신청은_하나다() throws Exception {
        club(30, ClubJoinType.APPROVAL);
        long userId = newUser();

        List<String> results = runTogether(same(() -> join(userId)));

        assertThat(results).filteredOn(CREATED::equals).hasSize(1);
        assertThat(results).filteredOn(result -> !CREATED.equals(result)).containsOnly(OK);
        assertThat(requests("PENDING")).isEqualTo(1);
    }

    @RepeatedTest(5)
    void 마지막_한_자리에_여러_신청을_동시에_승인해도_한_명만_들어가고_나머지는_대기로_남는다() throws Exception {
        club(2, ClubJoinType.APPROVAL);
        List<Callable<String>> tasks = new ArrayList<>();
        for (int i = 0; i < THREADS; i++) {
            long requestId = request(newUser());
            tasks.add(() -> done(() -> requestService.approve(clubId, requestId, leaderId)));
        }

        List<String> results = runTogether(tasks);

        assertThat(results).filteredOn(OK::equals).hasSize(1);
        assertThat(results).filteredOn(result -> !OK.equals(result)).containsOnly("CLUB_FULL");
        assertThat(memberCount()).isEqualTo(2);
        assertThat(requests("APPROVED")).isEqualTo(1);
        assertThat(requests("PENDING")).isEqualTo(THREADS - 1);
        assertThat(events("club.joined")).isEqualTo(1);
    }

    @RepeatedTest(10)
    void 한_신청의_승인_거절_취소_만료가_겹쳐도_하나만_되고_승인됐을_때만_멤버다() throws Exception {
        club(30, ClubJoinType.APPROVAL);
        long userId = newUser();
        long requestId = request(userId);
        Instant afterExpiry = Instant.now().plus(ClubJoinRequest.VALID_FOR).plusSeconds(60);

        List<String> results = runTogether(List.of(
                () -> done(() -> requestService.approve(clubId, requestId, leaderId)),
                () -> done(() -> requestService.approve(clubId, requestId, leaderId)),
                () -> done(() -> requestService.reject(clubId, requestId, leaderId)),
                () -> done(() -> requestService.cancelMine(clubId, userId)),
                () -> expiry.expire(clubId, requestId, afterExpiry) ? OK : "SKIPPED"));

        assertThat(results).filteredOn(OK::equals).hasSize(1);
        assertThat(results).filteredOn(result -> !OK.equals(result))
                .isSubsetOf("CLUB_JOIN_REQUEST_NOT_PENDING", "CLUB_JOIN_REQUEST_NOT_FOUND", "SKIPPED");
        assertThat(requests("PENDING")).isZero();
        assertThat(memberCount()).isEqualTo(1 + requests("APPROVED"));
        assertThat(events("club.joined")).isEqualTo(requests("APPROVED"));
    }

    @RepeatedTest(5)
    void 바로_가입으로_바뀐_클럽에서_본인_가입과_승인이_겹쳐도_한_번만_들어간다() throws Exception {
        club(30, ClubJoinType.INSTANT);
        long userId = newUser();
        long requestId = request(userId);

        List<String> results = runTogether(List.of(
                () -> join(userId),
                () -> done(() -> requestService.approve(clubId, requestId, leaderId))));

        // 가입이 먼저면 승인은 이미 처리된 신청이고, 승인이 먼저면 가입은 이미 멤버라 200이다
        assertThat(results).isIn(List.of(CREATED, "CLUB_JOIN_REQUEST_NOT_PENDING"), List.of(OK, OK));
        assertThat(memberCount()).isEqualTo(2);
        assertThat(requests("APPROVED")).isEqualTo(1);
        assertThat(events("club.joined")).isEqualTo(1);
    }

    @RepeatedTest(5)
    void 정원을_줄이는_것과_가입이_겹쳐도_인원이_정원을_넘지_않는다() throws Exception {
        club(30, ClubJoinType.INSTANT);
        List<Callable<String>> tasks = new ArrayList<>();
        tasks.add(() -> done(() -> editService.edit(clubId, leaderId,
                new ClubUpdateRequest(null, null, null, null, 4, null, null, null))));
        for (int i = 1; i < THREADS; i++) {
            long userId = newUser();
            tasks.add(() -> join(userId));
        }

        List<String> results = runTogether(tasks);

        assertThat(results).isSubsetOf(OK, CREATED, "CLUB_FULL", "CLUB_CAPACITY_BELOW_MEMBERS");
        assertThat(memberCount()).isEqualTo(1 + (int) results.stream().filter(CREATED::equals).count());
        // 줄였으면 4명까지만 들어오고, 그 전에 4명을 넘겼으면 줄이지 못하고 모두 들어온다
        boolean reduced = results.get(0).equals(OK);
        assertThat(count("select capacity from clubs where id = ?", clubId)).isEqualTo(reduced ? 4 : 30);
        assertThat(memberCount()).isEqualTo(reduced ? 4 : THREADS);
    }

    @RepeatedTest(5)
    void 나가기와_가입이_겹쳐도_인원이_맞는다() throws Exception {
        club(5, ClubJoinType.INSTANT);
        List<Callable<String>> tasks = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            long leaving = newUser();
            ClubRows.addMember(jdbc, clubId, leaving, ClubRole.MEMBER);
            tasks.add(() -> done(() -> leaveService.leave(clubId, leaving)));
            long joining = newUser();
            tasks.add(() -> join(joining));
        }

        List<String> results = runTogether(tasks);

        assertThat(results).filteredOn(OK::equals).hasSize(4);
        assertThat(results).isSubsetOf(OK, CREATED, "CLUB_FULL");
        assertThat(memberCount()).isEqualTo(1 + (int) results.stream().filter(CREATED::equals).count());
        assertThat(events("club.left")).isEqualTo(4);
    }

    private static String done(Runnable work) {
        work.run();
        return OK;
    }

    private static List<Callable<String>> same(Callable<String> task) {
        List<Callable<String>> tasks = new ArrayList<>();
        for (int i = 0; i < THREADS; i++) {
            tasks.add(task);
        }
        return tasks;
    }

    /** 동시에 실행하고 결과를 넘긴 순서대로 모은다. 업무 규칙 위반이면 에러 코드다. 데드락 같은 그 밖의 예외는 그대로 던져 테스트가 실패한다. */
    private static List<String> runTogether(List<Callable<String>> tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        try {
            CountDownLatch ready = new CountDownLatch(tasks.size());
            CountDownLatch start = new CountDownLatch(1);
            List<Future<String>> futures = new ArrayList<>();
            for (Callable<String> task : tasks) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    try {
                        return task.call();
                    } catch (BusinessException e) {
                        return e.errorCode().name();
                    }
                }));
            }
            ready.await();
            start.countDown();
            List<String> results = new ArrayList<>();
            for (Future<String> future : futures) {
                results.add(future.get(30, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }
}
