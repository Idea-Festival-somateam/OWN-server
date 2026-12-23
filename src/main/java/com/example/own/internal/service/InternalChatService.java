package com.example.own.internal.service;

import com.example.own.block.service.BlockQuery;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.internal.dto.DirectChatPermissionResponse;
import com.example.own.internal.dto.DirectChatPermissionResponse.DeniedReason;
import com.example.own.internal.dto.InternalNotificationRequest;
import com.example.own.internal.dto.InternalNotificationResponse;
import com.example.own.moderation.service.Timeouts;
import com.example.own.notification.domain.NotificationType;
import com.example.own.notification.service.NotificationMessage;
import com.example.own.notification.service.NotificationSender;
import com.example.own.user.domain.User;
import com.example.own.user.repository.UserRepository;
import java.time.OffsetDateTime;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Nest의 1:1 채팅·메시지 요청이 쓰는 내부 API (PRD BR-20, BR-25, BR-26, contracts/api/07-server-to-server.md). */
@Service
public class InternalChatService {

    private final UserRepository userRepository;
    private final BlockQuery blockQuery;
    private final NotificationSender notificationSender;
    private final Timeouts timeouts;

    public InternalChatService(UserRepository userRepository, BlockQuery blockQuery,
                               NotificationSender notificationSender, Timeouts timeouts) {
        this.timeouts = timeouts;
        this.userRepository = userRepository;
        this.blockQuery = blockQuery;
        this.notificationSender = notificationSender;
    }

    /**
     * 두 사람 사이에 메시지 요청·1:1 대화를 해도 되는지. 어느 한쪽이 없으면 USER_WITHDRAWN, 어느 쪽으로든 차단 관계면
     * BLOCKED. 항상 DB의 최신 값으로 판단한다.
     */
    @Transactional(readOnly = true)
    public DirectChatPermissionResponse permission(long userId, long targetUserId) {
        OffsetDateTime timeoutUntil = timeouts.blockedUntil(userId, null);
        if (!userRepository.existsById(userId) || !userRepository.existsById(targetUserId)) {
            return DirectChatPermissionResponse.deny(DeniedReason.USER_WITHDRAWN, timeoutUntil);
        }
        if (blockQuery.isBlockedBetween(userId, targetUserId)) {
            return DirectChatPermissionResponse.deny(DeniedReason.BLOCKED, timeoutUntil);
        }
        return DirectChatPermissionResponse.allow(timeoutUntil);
    }

    /**
     * 메시지 요청 알림을 만든다. 받는 사람이 메시지 요청 알림을 꺼 두었으면 만들지 않고 notificationId가 null이다.
     * 트랜잭션 없이 부른다: 알림은 NotificationSender가 자기 트랜잭션으로 만든다 (커넥션을 둘 잡지 않게).
     *
     * @throws BusinessException INVALID_REQUEST: 메시지 요청 알림이 아닌 종류.
     *                           USER_NOT_FOUND: 받는 사람이나 actor가 없을 때
     */
    public InternalNotificationResponse createNotification(InternalNotificationRequest request) {
        if (request.type() != NotificationType.MESSAGE_REQUEST_RECEIVED
                && request.type() != NotificationType.MESSAGE_REQUEST_ACCEPTED) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
        if (!userRepository.existsById(request.userId())) {
            throw new BusinessException(ErrorCode.USER_NOT_FOUND);
        }
        String actorNickname = userRepository.findById(request.actorUserId())
                .map(User::getNickname)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        NotificationMessage message = request.type() == NotificationType.MESSAGE_REQUEST_RECEIVED
                ? NotificationMessage.messageRequestReceived(request.userId(), request.requestId(), actorNickname)
                : NotificationMessage.messageRequestAccepted(request.userId(), request.requestId(), actorNickname);
        return new InternalNotificationResponse(notificationSender.create(message));
    }
}
