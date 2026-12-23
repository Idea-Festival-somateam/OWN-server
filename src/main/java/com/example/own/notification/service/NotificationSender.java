package com.example.own.notification.service;

import com.example.own.notification.domain.Notification;
import com.example.own.notification.repository.NotificationRepository;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.RejectedExecutionException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 다른 도메인이 앱 내 알림을 만들 때 부른다 (PRD BR-26, FR-NOTI-01, FR-NOTI-02, FR-NOTI-08).
 *
 * <p>사용법: 참가 확정처럼 알림이 따르는 작업의 트랜잭션 안에서
 * {@code notificationSender.send(NotificationMessage.participationConfirmed(...))}를 부른다.
 * <ul>
 *   <li>본 작업(send를 부른 트랜잭션)이 커밋된 뒤에 알림 전용 스레드가 새 트랜잭션으로 만든다. 롤백되면 알림도 만들지 않는다.
 *       부른 트랜잭션이 REQUIRES_NEW로 중첩돼 있으면 그 트랜잭션이 커밋될 때 만든다 (바깥이 나중에 롤백돼도 남는다).</li>
 *   <li>알림 만들기가 실패해도 본 작업은 되돌리지 않고, 예외도 부른 쪽에 던지지 않는다. 실패는 로그로 남긴다.</li>
 *   <li>받는 사람이 그 종류를 꺼 두었으면 만들지 않는다 (필수 알림인 참가 확정·일정 변경은 늘 만든다).</li>
 *   <li>트랜잭션 밖에서 부르면 바로 전용 스레드에 넘긴다 (실패해도 던지지 않는 것은 같다).
 *       {@code @TransactionalEventListener(AFTER_COMMIT)} 안도 여기에 해당한다. AFTER_ROLLBACK·AFTER_COMPLETION 리스너나
 *       NOT_SUPPORTED 메서드 안에서 부르면 바깥 결과와 상관없이 만드니, 그런 곳에서는 부르지 않는다.</li>
 *   <li>{@link NotificationMessage}를 만드는 일은 부르는 쪽에서 send보다 먼저 일어난다. 필수 값을 빠뜨리는 것 같은
 *       부르는 쪽 버그는 거기서 예외가 나고 본 작업도 실패한다. "실패해도 본 작업 유지"는 저장 단계에 대한 약속이다.</li>
 *   <li>요청 스레드는 알림을 기다리지 않는다. 그래서 응답이 나간 직후에는 알림이 아직 목록에 없을 수 있다.
 *       한 트랜잭션에서 보낸 알림은 보낸 순서대로 만든다 (다른 트랜잭션끼리는 대체로 커밋된 순서다).
 *       대기열은 메모리에만 있어서, 서버가 갑자기 꺼지거나 대기열이 가득 차면 그 알림은 사라진다.</li>
 * </ul>
 */
@Service
public class NotificationSender {

    private static final Logger log = LoggerFactory.getLogger(NotificationSender.class);

    private final NotificationRepository notificationRepository;
    private final NotificationSettingService settingService;
    private final Clock clock;
    private final TransactionTemplate newTransaction;
    private final TaskExecutor executor;

    public NotificationSender(NotificationRepository notificationRepository, NotificationSettingService settingService,
                              Clock clock, PlatformTransactionManager txManager,
                              @Qualifier(NotificationExecutorConfig.NAME) TaskExecutor executor) {
        this.notificationRepository = notificationRepository;
        this.settingService = settingService;
        this.clock = clock;
        this.newTransaction = new TransactionTemplate(txManager);
        this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.executor = executor;
    }

    /** 본 작업이 커밋된 뒤에 알림을 만든다. 실패해도 던지지 않는다. */
    public void send(NotificationMessage message) {
        if (TransactionSynchronizationManager.isActualTransactionActive()
                && TransactionSynchronizationManager.isSynchronizationActive()) {
            // afterCommit이 아니라 afterCompletion에서 만든다. 다른 동기화의 afterCommit 안에서 send를 불러도
            // afterCompletion은 그때의 목록을 다시 읽어서 불리지만, afterCommit은 이미 도는 목록이라 불리지 않는다.
            // 이 시점엔 바깥 트랜잭션의 커넥션이 아직 묶여 있어서, 여기서 바로 만들지 않고 전용 스레드에 넘긴다.
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status == STATUS_COMMITTED) {
                        createLater(message);
                    }
                }
            });
            return;
        }
        createLater(message);
    }

    /**
     * 지금 새 트랜잭션으로 알림을 만들고 번호를 돌려준다. 받는 사람이 이 종류를 꺼 두었으면 만들지 않고 null이다
     * (필수 알림은 끌 수 없다, BR-26). 실패하면 예외가 그대로 나간다.
     * 응답에 번호를 줘야 하는 내부 API(POST /internal/v1/notifications)가 쓴다.
     */
    public Long create(NotificationMessage message) {
        return newTransaction.execute(status -> {
            if (!settingService.allows(message.userId(), message.type())) {
                return null;
            }
            return notificationRepository.save(new Notification(
                    message.userId(), message.type(), message.title(), message.body(),
                    message.postId(), message.requestId(), message.clubId(),
                    clock.instant().truncatedTo(ChronoUnit.SECONDS))).getId();
        });
    }

    private void createLater(NotificationMessage message) {
        try {
            executor.execute(() -> createQuietly(message));
        } catch (RejectedExecutionException e) {
            // 대기열이 가득 찼거나 서버가 꺼지는 중이다. 알림보다 본 작업이 먼저라 버리고 로그만 남긴다 (BR-26)
            log.error("알림 대기열에 넣지 못했다 type={} userId={} postId={} requestId={} clubId={}",
                    message.type(), message.userId(), message.postId(), message.requestId(), message.clubId(), e);
        }
    }

    private void createQuietly(NotificationMessage message) {
        try {
            create(message);
        } catch (RuntimeException e) {
            // 문구에는 사용자가 쓴 글 제목이 들어 있으니 종류와 대상만 남긴다
            log.error("알림을 만들지 못했다 type={} userId={} postId={} requestId={} clubId={}",
                    message.type(), message.userId(), message.postId(), message.requestId(), message.clubId(), e);
        }
    }
}
