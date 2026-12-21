package com.example.own.participation;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.own.event.EventPublisher;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.participation.dto.ParticipationResponse;
import com.example.own.participation.repository.ParticipationRepository;
import com.example.own.participation.service.ParticipationCancelService;
import com.example.own.participation.service.ParticipationJoinService;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostConditions;
import com.example.own.post.dto.PostUpdateRequest;
import com.example.own.post.repository.PostRepository;
import com.example.own.post.dto.PostScheduleRequest;
import com.example.own.post.service.PostEditService;
import com.example.own.post.service.PostRemoveService;
import com.example.own.post.service.PostScheduleService;
import com.example.own.post.service.PostStateService;
import com.example.own.support.UserRows;
import com.example.own.user.domain.Region;
import com.example.own.user.domain.Sport;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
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
 * 참가 신청 동시성 (PRD BR-09a, 10.2, 13장, 감사 지시문 5-1). 모집글 행 비관적 락과 중복 확정 유니크 제약이 실제로 정원을 지키는지 본다.
 *
 * <p>서비스 메서드를 직접 부르고(인증 필터 없이), 테스트 클래스에는 @Transactional을 붙이지 않는다(스레드마다 트랜잭션이 따로여야 한다).
 * 결과는 엔티티 캐시가 아니라 DB를 직접 세어 확인한다. 테스트 DB는 H2(MySQL 모드)라서 락 동작이 MySQL과 다를 수 있다.
 * ./gradlew concurrencyTest 로만 돈다.
 */
@Tag("concurrency")
@SpringBootTest
class ParticipationConcurrencyTest {

    static final int CAPACITY = 6;
    static final Set<ErrorCode> CLOSED_ERRORS = Set.of(ErrorCode.CAPACITY_FULL, ErrorCode.POST_NOT_OPEN);

    @Autowired
    ParticipationJoinService joinService;

    @Autowired
    PostEditService editService;

    @Autowired
    ParticipationCancelService cancelService;

    @Autowired
    PostRemoveService removeService;

    @Autowired
    PostScheduleService scheduleService;

    @Autowired
    PostStateService stateService;

    @Autowired
    PostRepository posts;

    @Autowired
    ParticipationRepository participations;

    @Autowired
    JdbcTemplate jdbc;

    @MockitoBean
    EventPublisher events;

    long authorId;
    long postId;
    final List<Long> userIds = new ArrayList<>();

    @BeforeEach
    void setUp() {
        authorId = newUser();
    }

    @AfterEach
    void cleanUp() {
        participations.deleteAll();
        posts.deleteAll();
        for (long id : userIds) {
            jdbc.update("delete from users where id = ?", id);
        }
        userIds.clear();
    }

    private long newUser() {
        String key = UUID.randomUUID().toString().substring(0, 8);
        long id = UserRows.insert(jdbc, key + "@example.com", "u" + key);
        userIds.add(id);
        return id;
    }

    private List<Long> newUsers(int count) {
        List<Long> ids = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            ids.add(newUser());
        }
        return ids;
    }

    /** 정원 CAPACITY, 확정 1(작성자). 시작은 이틀 뒤이고 마감은 deadlineFromNow 뒤(null이면 시작 시간). */
    private void savePost(Duration deadlineFromNow) {
        savePost(deadlineFromNow, CAPACITY);
    }

    /** 정원을 정해서 만든다. */
    private void savePost(Duration deadlineFromNow, int capacity) {
        Instant start = Instant.now().plus(Duration.ofDays(2));
        Instant deadline = deadlineFromNow == null ? null : Instant.now().plus(deadlineFromNow);
        Post post = Post.create(authorId, "동시성", Sport.BADMINTON, null, Region.BUK_GU, "장소", start,
                start.plus(Duration.ofHours(2)), deadline, capacity, PostConditions.NONE, List.of(), "설명", Instant.now());
        postId = posts.saveAndFlush(post).getId();
    }

    /** 한 작업의 결과. 성공이면 error가 null이고, BusinessException이면 code가 있고, 그 밖의 예외면 unexpected가 있다. */
    record Outcome(Object result, ErrorCode error, Throwable unexpected) {
        boolean created() {
            return result instanceof ParticipationResponse.Result r && r.created();
        }

        boolean existing() {
            return result instanceof ParticipationResponse.Result r && !r.created();
        }
    }

    /** 모두 한꺼번에 출발시키고, 끝날 때까지 기다려 결과를 모은다. */
    private List<Outcome> runTogether(List<? extends Callable<?>> tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        CountDownLatch ready = new CountDownLatch(tasks.size());
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Outcome>> futures = new ArrayList<>();
        for (Callable<?> task : tasks) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await();
                try {
                    return new Outcome(task.call(), null, null);
                } catch (BusinessException e) {
                    return new Outcome(null, e.errorCode(), null);
                } catch (Throwable e) {
                    return new Outcome(null, null, e);
                }
            }));
        }
        ready.await();
        start.countDown();
        List<Outcome> outcomes = new ArrayList<>();
        for (Future<Outcome> future : futures) {
            outcomes.add(future.get(60, TimeUnit.SECONDS));
        }
        pool.shutdown();
        assertThat(pool.awaitTermination(30, TimeUnit.SECONDS)).isTrue();
        return outcomes;
    }

    private List<Callable<ParticipationResponse.Result>> joins(List<Long> applicants) {
        List<Callable<ParticipationResponse.Result>> tasks = new ArrayList<>();
        for (long userId : applicants) {
            tasks.add(() -> joinService.join(postId, userId));
        }
        return tasks;
    }

    private static void assertNoUnexpected(List<Outcome> outcomes) {
        // 데드락, 락 타임아웃 같은 예상 밖의 예외는 실패다 (PRD 10.2)
        for (Outcome outcome : outcomes) {
            assertThat(outcome.unexpected()).as("예상 밖의 예외").isNull();
        }
    }

    private int confirmedRows() {
        return jdbc.queryForObject("select count(*) from participations where post_id = ? and status = 'CONFIRMED'",
                Integer.class, postId);
    }

    private int distinctConfirmedUsers() {
        return jdbc.queryForObject(
                "select count(distinct user_id) from participations where post_id = ? and status = 'CONFIRMED'",
                Integer.class, postId);
    }

    private java.util.Map<String, Object> postRow() {
        return jdbc.queryForMap("select status, closed_reason, confirmed_count, capacity from posts where id = ?", postId);
    }

    /** 인원과 상태가 서로 맞는지 (전이표): 확정 인원 = 확정 기록 + 작성자, 정원 이하, 정원이면 모집 완료(정원)이고 아니면 모집 중. */
    private void assertConsistent() {
        var row = postRow();
        int confirmedCount = ((Number) row.get("CONFIRMED_COUNT")).intValue();
        int capacity = ((Number) row.get("CAPACITY")).intValue();
        assertThat(confirmedCount).as("확정 인원은 확정 기록 + 작성자").isEqualTo(confirmedRows() + 1);
        assertThat(confirmedCount).as("확정 인원은 정원 이하").isLessThanOrEqualTo(capacity);
        assertThat(distinctConfirmedUsers()).as("한 사람의 확정은 하나").isEqualTo(confirmedRows());
        if (confirmedCount == capacity) {
            assertThat(row.get("STATUS")).isEqualTo("CLOSED");
            assertThat(row.get("CLOSED_REASON")).isEqualTo("CAPACITY");
        } else {
            assertThat(row.get("STATUS")).isEqualTo("OPEN");
            assertThat(row.get("CLOSED_REASON")).isNull();
        }
    }

    // --- 시나리오 1: 정원보다 많은 사람이 동시에 신청 ---

    @RepeatedTest(5)
    void 정원보다_많은_동시_신청에도_정원을_넘지_않는다() throws Exception {
        savePost(null);
        List<Outcome> outcomes = runTogether(joins(newUsers(CAPACITY * 5)));

        assertNoUnexpected(outcomes);
        // 작성자가 한 자리를 차지하므로 받을 수 있는 참가자는 정원 - 1명이다
        assertThat(outcomes.stream().filter(Outcome::created).count()).isEqualTo(CAPACITY - 1);
        assertThat(confirmedRows()).isEqualTo(CAPACITY - 1);
        // 나머지는 정원이 찼다는 기대한 에러만 받는다 (마지막 자리가 차 뒤에는 모집 완료라서 POST_NOT_OPEN도 가능하다)
        outcomes.stream().filter(o -> !o.created()).forEach(o -> assertThat(o.error()).isIn(CLOSED_ERRORS));
        assertThat(postRow().get("CONFIRMED_COUNT")).isEqualTo(CAPACITY);
        assertConsistent();
    }

    @RepeatedTest(3)
    void 자리가_하나_남았을_때_동시_신청은_한_명만_확정된다() throws Exception {
        savePost(null);
        jdbc.update("update posts set confirmed_count = ? where id = ?", CAPACITY - 1, postId);
        // 확정 기록 4개를 맞춰 둔다
        for (long other : newUsers(CAPACITY - 2)) {
            jdbc.update("insert into participations (post_id, user_id, status, confirmed_user_id, created_at) values (?, ?, 'CONFIRMED', ?, ?)",
                    postId, other, other, java.sql.Timestamp.from(Instant.now()));
        }

        List<Outcome> outcomes = runTogether(joins(newUsers(20)));

        assertNoUnexpected(outcomes);
        assertThat(outcomes.stream().filter(Outcome::created).count()).isEqualTo(1);
        outcomes.stream().filter(o -> !o.created()).forEach(o -> assertThat(o.error()).isIn(CLOSED_ERRORS));
        assertThat(postRow().get("CONFIRMED_COUNT")).isEqualTo(CAPACITY);
        assertConsistent();
    }

    // --- 시나리오 2: 같은 사람이 동시에 여러 번 신청 ---

    @RepeatedTest(5)
    void 같은_사람이_동시에_여러_번_신청해도_확정은_하나뿐이다() throws Exception {
        savePost(null);
        long user = newUser();
        List<Callable<ParticipationResponse.Result>> tasks = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            tasks.add(() -> joinService.join(postId, user));
        }

        List<Outcome> outcomes = runTogether(tasks);

        assertNoUnexpected(outcomes);
        assertThat(outcomes).allMatch(o -> o.error() == null);
        // 처음 확정된 요청 하나만 201이고 나머지는 200과 같은 참가 정보다
        assertThat(outcomes.stream().filter(Outcome::created).count()).isEqualTo(1);
        assertThat(outcomes.stream().filter(Outcome::existing).count()).isEqualTo(19);
        assertThat(outcomes.stream().map(o -> ((ParticipationResponse.Result) o.result()).body().participationId()).distinct().count()).isEqualTo(1);
        assertThat(confirmedRows()).isEqualTo(1);
        assertThat(postRow().get("CONFIRMED_COUNT")).isEqualTo(2);
        assertConsistent();
    }

    @RepeatedTest(3)
    void 여러_사람이_각각_여러_번_섞여_신청해도_사람마다_하나이고_정원을_넘지_않는다() throws Exception {
        savePost(null);
        List<Long> applicants = newUsers(CAPACITY * 2);
        List<Callable<ParticipationResponse.Result>> tasks = new ArrayList<>();
        for (long user : applicants) {
            for (int i = 0; i < 3; i++) {
                tasks.add(() -> joinService.join(postId, user));
            }
        }

        List<Outcome> outcomes = runTogether(tasks);

        assertNoUnexpected(outcomes);
        assertThat(confirmedRows()).isEqualTo(CAPACITY - 1);
        assertThat(distinctConfirmedUsers()).isEqualTo(CAPACITY - 1);
        assertThat(outcomes.stream().filter(Outcome::created).count()).isEqualTo(CAPACITY - 1);
        assertConsistent();
    }

    // --- 시나리오 3: 정원 변경과 참가 신청이 동시에 ---

    @RepeatedTest(5)
    void 정원_변경과_참가_신청이_동시에_와도_확정_인원은_정원_이하이고_상태가_전이표와_맞다() throws Exception {
        savePost(null);
        List<Callable<ParticipationResponse.Result>> tasks = new ArrayList<>(joins(newUsers(24)));
        // 정원을 줄였다 늘렸다 하는 작성자의 요청들. 확정 인원보다 적게 줄이면 CAPACITY_BELOW_CONFIRMED로 거절된다
        for (int capacity : new int[] {3, 8, 4, 10, 2, 7}) {
            tasks.add(() -> {
                editService.edit(postId, authorId, new PostUpdateRequest(null, null, capacity, null, null));
                return null;
            });
        }

        List<Outcome> outcomes = runTogether(tasks);

        assertNoUnexpected(outcomes);
        outcomes.forEach(o -> {
            if (o.error() != null) {
                assertThat(o.error()).isIn(ErrorCode.CAPACITY_FULL, ErrorCode.POST_NOT_OPEN, ErrorCode.CAPACITY_BELOW_CONFIRMED);
            }
        });
        assertConsistent();
    }

    // --- 시나리오 4: 마감 시간 경계에서 신청 ---

    @RepeatedTest(3)
    void 마감_시간_경계에서_신청해도_마감_뒤에는_확정되지_않는다() throws Exception {
        // 신청자를 먼저 만들어 두고(시간 오차를 줄인다), 마감을 1초 뒤로 잡는다. 정원은 넉넉해서 정원이 아니라 마감이 경계다
        List<Long> applicants = newUsers(25);
        savePost(Duration.ofSeconds(1), 50);
        Instant deadline = jdbc.queryForObject("select deadline_at from posts where id = ?", java.sql.Timestamp.class, postId)
                .toInstant();
        // 신청이 마감 전(약 0.6초)부터 마감 뒤(약 1.4초)까지 40ms 간격으로 차례로 들어온다
        List<Callable<ParticipationResponse.Result>> tasks = new ArrayList<>();
        for (int i = 0; i < applicants.size(); i++) {
            long user = applicants.get(i);
            long delayMillis = 600L + i * 32L;
            tasks.add(() -> {
                Thread.sleep(delayMillis);
                return joinService.join(postId, user);
            });
        }

        List<Outcome> outcomes = runTogether(tasks);

        assertNoUnexpected(outcomes);
        // 확정된 기록은 모두 마감 시간 전에 만들어졌다
        List<java.sql.Timestamp> createdAts = jdbc.queryForList(
                "select created_at from participations where post_id = ? and status = 'CONFIRMED'", java.sql.Timestamp.class, postId);
        assertThat(createdAts).as("마감 전에 들어온 신청은 확정돼야 경계를 확인한 것이다").isNotEmpty();
        assertThat(createdAts).allSatisfy(createdAt -> assertThat(createdAt.toInstant()).isBefore(deadline));
        // 마감 뒤 신청은 자동 마감 작업이 돌지 않았으므로 DEADLINE_PASSED로 거절된다
        outcomes.stream().filter(o -> o.error() != null).forEach(o -> assertThat(o.error()).isEqualTo(ErrorCode.DEADLINE_PASSED));
        assertThat(outcomes.stream().filter(o -> o.error() == ErrorCode.DEADLINE_PASSED).count())
                .as("마감 뒤에 들어온 신청이 있어야 경계를 확인한 것이다").isPositive();
        assertThat(confirmedRows()).isEqualTo((int) outcomes.stream().filter(Outcome::created).count());
        assertConsistent();
    }

    // --- 참가 취소가 겹치는 시나리오 (감사 지시문 5-1의 4, 5, 6, 9, 10) ---

    /** 확정 기록과 확정 인원을 직접 맞춘다 (신청 API를 거치지 않고 준비한다). */
    private void confirmedParticipant(long userId) {
        jdbc.update("insert into participations (post_id, user_id, status, confirmed_user_id, created_at) values (?, ?, 'CONFIRMED', ?, ?)",
                postId, userId, userId, java.sql.Timestamp.from(Instant.now()));
        jdbc.update("update posts set confirmed_count = confirmed_count + 1 where id = ?", postId);
    }

    /** 정원이 찬 글: 작성자와 확정 참가자 5명이고 모집 완료(정원)이다. @return 확정 참가자들 */
    private List<Long> saveFullPost() {
        savePost(null);
        List<Long> participants = newUsers(CAPACITY - 1);
        participants.forEach(this::confirmedParticipant);
        jdbc.update("update posts set status = 'CLOSED', closed_reason = 'CAPACITY' where id = ?", postId);
        return participants;
    }

    @RepeatedTest(5)
    void 마지막_자리에_대한_신청과_다른_사람의_취소가_동시에_와도_인원과_상태가_맞다() throws Exception {
        List<Long> participants = saveFullPost();
        long canceller = participants.get(0);
        List<Callable<?>> tasks = new ArrayList<>();
        tasks.add(() -> cancelService.cancel(postId, canceller));
        for (long applicant : newUsers(10)) {
            tasks.add(() -> joinService.join(postId, applicant));
        }

        List<Outcome> outcomes = runTogether(tasks);

        assertNoUnexpected(outcomes);
        // 비는 자리는 하나뿐이라, 새로 확정되는 사람은 많아야 한 명이다
        long created = outcomes.stream().filter(Outcome::created).count();
        assertThat(created).isLessThanOrEqualTo(1);
        outcomes.stream().filter(o -> o.error() != null).forEach(o -> assertThat(o.error()).isIn(CLOSED_ERRORS));
        // 취소는 마감 전이라 항상 성공한다. 취소한 사람은 확정이 아니다
        assertThat(jdbc.queryForObject("select count(*) from participations where post_id = ? and user_id = ? and status = 'CONFIRMED'",
                Integer.class, postId, canceller)).isZero();
        assertThat(confirmedRows()).isEqualTo(CAPACITY - 2 + (int) created);
        assertConsistent();
    }

    @RepeatedTest(5)
    void 같은_사람의_취소가_동시에_여러_번_와도_인원은_한_번만_줄고_이벤트도_한_번이다() throws Exception {
        savePost(null);
        long user = newUser();
        confirmedParticipant(user);
        List<Callable<?>> tasks = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            tasks.add(() -> cancelService.cancel(postId, user));
        }

        List<Outcome> outcomes = runTogether(tasks);

        assertNoUnexpected(outcomes);
        // 이미 취소한 요청의 재시도도 200이라 모두 성공이다
        assertThat(outcomes).allMatch(o -> o.error() == null);
        assertThat(confirmedRows()).isZero();
        assertThat(postRow().get("CONFIRMED_COUNT")).isEqualTo(1);
        org.mockito.Mockito.verify(events, org.mockito.Mockito.times(1)).publish(org.mockito.ArgumentMatchers.any());
        assertConsistent();
    }

    @RepeatedTest(5)
    void 참가_신청과_작성자의_모집_취소가_동시에_와도_취소_뒤에는_확정되지_않는다() throws Exception {
        savePost(null);
        confirmedParticipant(newUser());
        List<Callable<?>> tasks = new ArrayList<>();
        tasks.add(() -> removeService.cancel(postId, authorId, null));
        for (long applicant : newUsers(10)) {
            tasks.add(() -> joinService.join(postId, applicant));
        }

        List<Outcome> outcomes = runTogether(tasks);

        assertNoUnexpected(outcomes);
        // 모집 취소는 참가자가 이미 있어서 항상 성공하고, 취소 뒤의 신청은 모집 중이 아님으로 거절된다
        outcomes.stream().filter(o -> o.error() != null).forEach(o -> assertThat(o.error()).isEqualTo(ErrorCode.POST_NOT_OPEN));
        var row = postRow();
        assertThat(row.get("STATUS")).isEqualTo("CANCELLED");
        assertThat(row.get("CLOSED_REASON")).isNull();
        assertThat(((Number) row.get("CONFIRMED_COUNT")).intValue()).isEqualTo(confirmedRows() + 1);
        // 취소 전에 들어온 신청만 확정됐다
        assertThat(confirmedRows()).isEqualTo(1 + (int) outcomes.stream().filter(Outcome::created).count());
    }

    @RepeatedTest(5)
    void 참가_취소와_자동_마감_작업이_마감_시간_경계에서_동시에_돌아도_상태가_어긋나지_않는다() throws Exception {
        savePost(Duration.ofMillis(900));
        long user = newUser();
        confirmedParticipant(user);
        // 마감 시간 직전부터 직후까지 취소와 정기 작업이 겹쳐 돈다
        List<Callable<?>> tasks = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            long delay = 780L + i * 40L;
            tasks.add(() -> {
                Thread.sleep(delay);
                return cancelService.cancel(postId, user);
            });
            tasks.add(() -> {
                Thread.sleep(delay + 10);
                return stateService.process(Instant.now());
            });
        }

        List<Outcome> outcomes = runTogether(tasks);

        assertNoUnexpected(outcomes);
        outcomes.stream().filter(o -> o.error() != null).forEach(o -> assertThat(o.error()).isEqualTo(ErrorCode.CANCEL_DEADLINE_PASSED));
        var row = postRow();
        assertThat(((Number) row.get("CONFIRMED_COUNT")).intValue()).isEqualTo(confirmedRows() + 1);
        // 정원이 차지 않았는데 정원으로 닫혀 있으면 안 된다. 마감 뒤라면 모집 완료(마감)여도 된다
        assertThat(row.get("CLOSED_REASON")).isNotEqualTo("CAPACITY");
        assertThat(row.get("STATUS")).isIn("OPEN", "CLOSED");
        // 마감 전에 취소가 성공했다면 확정은 사라졌고, 모두 마감 뒤였다면 그대로 남아 있다
        boolean cancelledInTime = outcomes.stream().anyMatch(o -> o.result() instanceof com.example.own.participation.dto.ParticipationCancelResponse);
        assertThat(confirmedRows()).isEqualTo(cancelledInTime ? 0 : 1);
    }

    @RepeatedTest(5)
    void 일정_변경과_참가_취소가_동시에_와도_인원이_맞고_둘_다_성공한다() throws Exception {
        savePost(null);
        long user = newUser();
        confirmedParticipant(user);
        OffsetDateTime newStart = OffsetDateTime.now().plusDays(3).withNano(0);
        List<Callable<?>> tasks = new ArrayList<>();
        tasks.add(() -> cancelService.cancel(postId, user));
        tasks.add(() -> scheduleService.change(postId, authorId,
                new PostScheduleRequest(newStart, newStart.plusHours(2), null, Region.SEO_GU, "새 장소", null)));

        List<Outcome> outcomes = runTogether(tasks);

        assertNoUnexpected(outcomes);
        assertThat(outcomes).allMatch(o -> o.error() == null);
        assertThat(confirmedRows()).isZero();
        assertThat(jdbc.queryForObject("select place from posts where id = ?", String.class, postId)).isEqualTo("새 장소");
        assertConsistent();
    }

    @RepeatedTest(3)
    void 취소와_재신청이_같은_사람에게서_동시에_와도_확정은_많아야_하나이고_인원이_맞다() throws Exception {
        savePost(null);
        long user = newUser();
        confirmedParticipant(user);
        List<Callable<?>> tasks = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            tasks.add(() -> cancelService.cancel(postId, user));
            tasks.add(() -> joinService.join(postId, user));
        }

        List<Outcome> outcomes = runTogether(tasks);

        assertNoUnexpected(outcomes);
        assertThat(outcomes).allMatch(o -> o.error() == null);
        assertThat(confirmedRows()).isLessThanOrEqualTo(1);
        assertConsistent();
    }
}
