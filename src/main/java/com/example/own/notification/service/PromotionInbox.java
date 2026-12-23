package com.example.own.notification.service;

import com.example.own.global.config.ClockConfig;
import com.example.own.notification.domain.Notification;
import com.example.own.notification.domain.NotificationType;
import com.example.own.notification.repository.NotificationRepository;
import com.example.own.notification.repository.NotificationSettingRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 홍보 알림을 받을 수 있는 사람과 홍보 알림 만들기 (PRD v2 BR-91). */
@Component
public class PromotionInbox {

    /** 한 사람이 하루에 받는 추천 모임 알림 수 */
    static final int MAX_PER_DAY = 3;

    private final NotificationRepository notifications;
    private final NotificationSettingRepository settings;
    private final Clock clock;

    PromotionInbox(NotificationRepository notifications, NotificationSettingRepository settings, Clock clock) {
        this.notifications = notifications;
        this.settings = settings;
        this.clock = clock;
    }

    /** 추천 모임 알림을 껐거나 오늘 이미 3개 받은 사람. 하루는 한국 시간 자정에 바뀐다 */
    @Transactional(readOnly = true)
    public Set<Long> closedToPromotedPost(Collection<Long> userIds, Instant now) {
        if (userIds.isEmpty()) {
            return Set.of();
        }
        Instant today = now.atZone(ClockConfig.SEOUL).toLocalDate().atStartOfDay(ClockConfig.SEOUL).toInstant();
        Set<Long> closed = new HashSet<>(settings.findPromotedPostOff(userIds));
        closed.addAll(notifications.findReceivedAtLeast(userIds, NotificationType.PROMOTED_POST, today, MAX_PER_DAY));
        return closed;
    }

    /** 클럽 홍보 알림을 끈 사람. 하루 수는 세지 않는다 */
    @Transactional(readOnly = true)
    public Set<Long> closedToClubPromotion(Collection<Long> userIds) {
        return userIds.isEmpty() ? Set.of() : settings.findClubPromotionOff(userIds);
    }

    /** 받을 사람을 이미 고른 홍보 알림을 부른 쪽의 트랜잭션에서 만든다. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void saveAll(List<NotificationMessage> messages) {
        Instant now = clock.instant().truncatedTo(ChronoUnit.SECONDS);
        notifications.saveAll(messages.stream().map(message -> message.toNotification(now)).toList());
    }
}
