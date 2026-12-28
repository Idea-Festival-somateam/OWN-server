package com.example.own.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.verify;

import com.example.own.club.domain.ClubRole;
import com.example.own.moderation.domain.FlaggedSource;
import com.example.own.moderation.domain.ModerationCategory;
import com.example.own.notification.domain.Notification;
import com.example.own.notification.repository.NotificationRepository;
import com.example.own.post.domain.ClosedReason;
import com.example.own.support.NotificationSettingRows;
import com.example.own.support.UserRows;
import com.example.own.user.domain.Level;
import com.example.own.user.domain.Sport;
import com.zaxxer.hikari.HikariDataSource;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.LongStream;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.stubbing.Answer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 알림 만들기 메서드 (PRD BR-26, 이슈 #30). 테스트 트랜잭션 없이 실제 커밋·롤백으로 본다.
 * "본 작업"은 회원 한 명을 저장하는 것으로 대신한다.
 */
@SpringBootTest
class NotificationSenderTest {

    @Autowired
    NotificationSender sender;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PlatformTransactionManager txManager;

    @Autowired
    NotificationSettingService settingService;

    @Autowired
    @Qualifier(NotificationExecutorConfig.NAME)
    ThreadPoolTaskExecutor executor;

    @Autowired
    DataSource dataSource;

    @MockitoSpyBean
    NotificationRepository notificationRepository;

    TransactionTemplate tx;
    long receiverId;
    long notificationBaseline;

    @BeforeEach
    void setUp() {
        tx = new TransactionTemplate(txManager);
        notificationBaseline = jdbc.queryForObject("select coalesce(max(id), 0) from notifications", Long.class);
        receiverId = UserRows.insert(jdbc, "받는사람");
    }

    @AfterEach
    void tearDown() {
        waitUntilCreated();
        jdbc.update("delete from notifications where id > ?", notificationBaseline);
        jdbc.update("delete from notification_settings where user_id = ?", receiverId);
        jdbc.update("delete from users where nickname in ('받는사람', '본작업')");
    }

    @Test
    void 본_작업이_커밋되면_알림이_만들어진다() {
        tx.executeWithoutResult(status -> {
            UserRows.insert(jdbc, "본작업");
            sender.send(message());
            assertThat(notifications()).as("커밋 전에는 만들지 않는다").isEmpty();
        });

        List<Map<String, Object>> rows = notifications();
        assertThat(rows).hasSize(1);
        Map<String, Object> row = rows.get(0);
        assertThat(row.get("user_id")).isEqualTo(receiverId);
        assertThat(row.get("type")).isEqualTo("PARTICIPATION_CONFIRMED");
        assertThat(row.get("title")).isEqualTo("새 참가자가 들어왔어요");
        assertThat(row.get("body")).isEqualTo("스매시님이 주말 배드민턴 초보 모임에 참가했어요.");
        assertThat(row.get("post_id")).isEqualTo(42L);
        assertThat(row.get("request_id")).isNull();
        assertThat(row.get("is_read")).isEqualTo(false);
        // 다른 도메인처럼 초 단위로 저장한다 (응답이 2026-12-02T22:30:00+09:00 형식이 되게)
        Instant createdAt = jdbc.queryForObject("select created_at from notifications where id = ?",
                java.sql.Timestamp.class, row.get("id")).toInstant();
        assertThat(createdAt.getNano()).isZero();
    }

    @Test
    void 본_작업이_롤백되면_알림도_만들지_않는다() {
        assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
            UserRows.insert(jdbc, "본작업");
            sender.send(message());
            throw new IllegalStateException("본 작업 실패");
        })).isInstanceOf(IllegalStateException.class);

        assertThat(notifications()).isEmpty();
        assertThat(workCount()).isZero();
    }

    @Test
    void 알림_만들기가_실패해도_본_작업은_커밋되고_예외가_나오지_않는다() {
        doThrow(new DataAccessResourceFailureException("DB 끊김"))
                .when(notificationRepository).save(any(Notification.class));

        assertThatCode(() -> tx.executeWithoutResult(status -> {
            UserRows.insert(jdbc, "본작업");
            sender.send(message());
        })).doesNotThrowAnyException();

        assertThat(workCount()).isEqualTo(1);
        assertThat(notifications()).isEmpty();
        verify(notificationRepository).save(any(Notification.class));
    }

    @Test
    void 트랜잭션_밖에서_불러도_만든다() {
        sender.send(message());

        assertThat(notifications()).hasSize(1);
    }

    @Test
    void 트랜잭션_밖에서_실패해도_예외가_나오지_않는다() {
        doThrow(new DataAccessResourceFailureException("DB 끊김"))
                .when(notificationRepository).save(any(Notification.class));

        assertThatCode(() -> sender.send(message())).doesNotThrowAnyException();
        assertThat(notifications()).isEmpty();
        verify(notificationRepository).save(any(Notification.class));
    }

    @Test
    void 다른_동기화의_afterCommit_안에서_불러도_만들어진다() {
        tx.executeWithoutResult(status -> TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        sender.send(message());
                    }
                }));

        assertThat(notifications()).hasSize(1);
    }

    @Test
    void 다른_동기화의_afterCompletion_안에서_불러도_만들어진다() {
        // @TransactionalEventListener(AFTER_COMMIT)가 실제로 도는 자리다
        tx.executeWithoutResult(status -> TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCompletion(int completionStatus) {
                        if (completionStatus == STATUS_COMMITTED) {
                            sender.send(message());
                        }
                    }
                }));

        assertThat(notifications()).hasSize(1);
    }

    @Test
    void 한_트랜잭션에서_여러_명에게_보내면_하나가_실패해도_나머지는_만들어진다() {
        long second = UserRows.insert(jdbc, "본작업");
        // 첫 저장만 실패하고 그다음은 실제 저장소로 보낸다 (저장소가 인터페이스라 callRealMethod는 못 쓴다)
        Answer<?> real = mockingDetails(notificationRepository).getMockCreationSettings().getDefaultAnswer();
        AtomicBoolean first = new AtomicBoolean(true);
        doAnswer(invocation -> {
            if (first.getAndSet(false)) {
                throw new DataAccessResourceFailureException("DB 끊김");
            }
            return real.answer(invocation);
        }).when(notificationRepository).save(any(Notification.class));

        tx.executeWithoutResult(status -> {
            sender.send(message());
            sender.send(NotificationMessage.scheduleChanged(second, 42, "배드민턴", Instant.now()));
        });

        assertThat(notifications()).as("첫 알림은 실패").isEmpty();
        assertThat(jdbc.queryForObject("select count(*) from notifications where id > ? and user_id = ?",
                Integer.class, notificationBaseline, second)).isEqualTo(1);
    }

    @Test
    void 읽기_전용_트랜잭션에서_불러도_커밋_뒤에_만들어진다() {
        TransactionTemplate readOnly = new TransactionTemplate(txManager);
        readOnly.setReadOnly(true);

        readOnly.executeWithoutResult(status -> sender.send(message()));

        assertThat(notifications()).hasSize(1);
    }

    @Test
    void 안쪽_REQUIRES_NEW가_커밋되면_바깥이_롤백돼도_알림은_남는다() {
        TransactionTemplate inner = new TransactionTemplate(txManager);
        inner.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
            inner.executeWithoutResult(innerStatus -> sender.send(message()));
            throw new IllegalStateException("바깥 실패");
        })).isInstanceOf(IllegalStateException.class);

        assertThat(notifications()).hasSize(1);
    }

    @Test
    void 커넥션_풀_크기만큼_동시에_커밋해도_서로_기다리다_멈추지_않는다() throws Exception {
        // 요청 스레드가 본 작업의 커넥션을 쥔 채 알림용 커넥션을 기다리면 여기서 30초 멈췄다가 알림이 모두 사라진다
        int poolSize = dataSource.unwrap(HikariDataSource.class).getMaximumPoolSize();
        CyclicBarrier allHoldConnection = new CyclicBarrier(poolSize);
        List<Future<?>> works = new ArrayList<>();
        try (ExecutorService requests = Executors.newFixedThreadPool(poolSize)) {
            for (int i = 0; i < poolSize; i++) {
                works.add(requests.submit(() -> tx.executeWithoutResult(status -> {
                    jdbc.queryForObject("select 1", Integer.class);
                    sender.send(message());
                    await(allHoldConnection);
                })));
            }
            for (Future<?> work : works) {
                work.get(10, TimeUnit.SECONDS);
            }
        }

        assertThat(notifications()).hasSize(poolSize);
    }

    @Test
    void 보낸_순서대로_만든다() {
        tx.executeWithoutResult(status -> {
            for (long postId = 1; postId <= 20; postId++) {
                sender.send(NotificationMessage.participationConfirmed(receiverId, postId, "배드민턴", "스매시"));
            }
        });

        assertThat(notifications()).extracting(row -> row.get("post_id"))
                .containsExactlyElementsOf(LongStream.rangeClosed(1, 20).boxed().toList());
    }

    @Test
    void 대기열이_가득_차도_본_작업은_커밋되고_예외가_나오지_않는다() {
        NotificationSender full = new NotificationSender(notificationRepository, settingService, Clock.systemUTC(),
                txManager, task -> {
                    throw new TaskRejectedException("대기열이 가득 찼다");
                });

        assertThatCode(() -> tx.executeWithoutResult(status -> {
            UserRows.insert(jdbc, "본작업");
            full.send(message());
        })).doesNotThrowAnyException();

        assertThat(workCount()).isEqualTo(1);
        assertThat(notifications()).isEmpty();
    }

    @Test
    void create는_바로_만들고_번호를_돌려준다() {
        Long id = sender.create(NotificationMessage.messageRequestReceived(receiverId, 501, "셔틀콕"));

        Map<String, Object> row = jdbc.queryForMap("select * from notifications where id = ?", id);
        assertThat(row.get("type")).isEqualTo("MESSAGE_REQUEST_RECEIVED");
        assertThat(row.get("request_id")).isEqualTo(501L);
        assertThat(row.get("post_id")).isNull();
        assertThat(row.get("body")).isEqualTo("셔틀콕님이 메시지 요청을 보냈어요.");
    }

    @Test
    void create는_실패하면_예외를_그대로_던진다() {
        doThrow(new DataAccessResourceFailureException("DB 끊김"))
                .when(notificationRepository).save(any(Notification.class));

        assertThatThrownBy(() -> sender.create(message())).isInstanceOf(DataAccessResourceFailureException.class);
    }

    // ---------- 알림 설정 (#32) ----------

    @Test
    void 받는_사람이_끈_종류는_만들지_않는다() {
        turnOffAllOptional();

        sender.send(NotificationMessage.postCancelled(receiverId, 42, "배드민턴", null));
        sender.send(NotificationMessage.participationCancelled(receiverId, 42, "배드민턴", "스매시"));
        sender.send(NotificationMessage.postClosed(receiverId, 42, "배드민턴", ClosedReason.CAPACITY));
        sender.send(NotificationMessage.messageRequestAccepted(receiverId, 501, "스매시"));
        sender.send(NotificationMessage.clubJoinRequested(receiverId, 7, "북구셔틀콕", "스매시"));
        sender.send(NotificationMessage.clubJoinApproved(receiverId, 7, "북구셔틀콕"));
        sender.send(NotificationMessage.clubJoinRejected(receiverId, 7, "북구셔틀콕"));
        sender.send(NotificationMessage.reviewOpened(receiverId, 7, 42, "배드민턴", Instant.now()));
        sender.send(NotificationMessage.mvpSelected(receiverId, 7, 42, "배드민턴"));
        sender.send(NotificationMessage.ownLevelChanged(receiverId, Sport.BADMINTON, Level.ENTRY, Level.BEGINNER));
        sender.send(NotificationMessage.timeoutReleaseRequested(receiverId, 7, "북구셔틀콕", "스매시"));
        sender.send(NotificationMessage.timeoutReleaseDecided(receiverId, 7, "북구셔틀콕", true));
        sender.send(NotificationMessage.postShortage(receiverId, 42, "배드민턴", Instant.now(), 2, 6));

        assertThat(notifications()).isEmpty();
    }

    @Test
    void 필수_알림은_설정과_상관없이_만든다() {
        turnOffAllOptional();

        sender.send(message());
        sender.send(NotificationMessage.scheduleChanged(receiverId, 42, "배드민턴", Instant.now()));
        sender.send(NotificationMessage.clubKicked(receiverId, 7, "북구셔틀콕", 0));
        sender.send(NotificationMessage.clubRoleChanged(receiverId, 7, "북구셔틀콕", ClubRole.STAFF));
        sender.send(NotificationMessage.attendanceRequested(receiverId, 7, 42, "배드민턴", Instant.now(), false, false));
        sender.send(NotificationMessage.noShow(receiverId, 7L, 42, "배드민턴", Instant.now()));
        sender.send(NotificationMessage.moderationWarned(receiverId, FlaggedSource.COMMENT,
                Set.of(ModerationCategory.INSULT)));
        sender.send(NotificationMessage.userTimedOut(receiverId, FlaggedSource.COMMENT,
                Set.of(ModerationCategory.INSULT), Instant.now()));

        assertThat(notifications()).extracting(row -> row.get("type")).containsExactlyInAnyOrder(
                "PARTICIPATION_CONFIRMED", "SCHEDULE_CHANGED", "CLUB_KICKED", "CLUB_ROLE_CHANGED",
                "ATTENDANCE_REQUESTED", "ATTENDANCE_NO_SHOW", "MODERATION_WARNED", "USER_TIMED_OUT");
    }

    @Test
    void 끈_종류면_create는_만들지_않고_null을_준다() {
        turnOffAllOptional();

        assertThat(sender.create(NotificationMessage.messageRequestReceived(receiverId, 501, "셔틀콕"))).isNull();
        assertThat(notifications()).isEmpty();
    }

    @Test
    void 켜_둔_종류는_만든다() {
        NotificationSettingRows.insert(jdbc, receiverId, false, "post_cancelled");

        sender.send(NotificationMessage.postCancelled(receiverId, 42, "배드민턴", null));

        assertThat(notifications()).hasSize(1);
    }

    private void turnOffAllOptional() {
        NotificationSettingRows.insert(jdbc, receiverId, false);
    }

    private NotificationMessage message() {
        return NotificationMessage.participationConfirmed(receiverId, 42, "주말 배드민턴 초보 모임", "스매시");
    }

    /** 지금까지 보낸 알림이 다 처리된 뒤의 목록 */
    private List<Map<String, Object>> notifications() {
        waitUntilCreated();
        return jdbc.queryForList("select * from notifications where id > ? and user_id = ? order by id",
                notificationBaseline, receiverId);
    }

    /** 알림 스레드는 하나이고 순서대로 처리한다. 빈 작업이 끝났으면 그 앞의 알림도 다 끝났다 */
    private void waitUntilCreated() {
        try {
            executor.submit(() -> { }).get(10, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new IllegalStateException("알림 처리가 끝나지 않았다", e);
        }
    }

    private static void await(CyclicBarrier barrier) {
        try {
            barrier.await(10, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private int workCount() {
        return jdbc.queryForObject("select count(*) from users where nickname = '본작업'", Integer.class);
    }
}
