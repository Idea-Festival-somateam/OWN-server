package com.example.own.notification.service;

import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.global.paging.CursorResponse;
import com.example.own.global.paging.IdCursor;
import com.example.own.notification.domain.Notification;
import com.example.own.notification.dto.NotificationResponse;
import com.example.own.notification.dto.UnreadCountResponse;
import com.example.own.notification.repository.NotificationRepository;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 내 알림 목록과 읽음 처리 (FR-NOTI-04, FR-NOTI-05). 모두 Access 토큰의 사용자 것만 다룬다. */
@Service
public class NotificationService {

    private final NotificationRepository notificationRepository;

    public NotificationService(NotificationRepository notificationRepository) {
        this.notificationRepository = notificationRepository;
    }

    /**
     * 내 알림을 최신순으로 (커서 페이지).
     *
     * @throws BusinessException INVALID_REQUEST: 서버가 만든 커서가 아닐 때
     */
    @Transactional(readOnly = true)
    public CursorResponse<NotificationResponse> list(long userId, String cursor, int size) {
        Long beforeId = IdCursor.decode(cursor);
        List<Notification> rows = notificationRepository.findPage(userId, beforeId, Limit.of(size + 1));
        boolean hasNext = rows.size() > size;
        List<Notification> page = hasNext ? rows.subList(0, size) : rows;
        String nextCursor = hasNext ? IdCursor.encode(page.getLast().getId()) : null;
        return new CursorResponse<>(page.stream().map(NotificationResponse::from).toList(), nextCursor, hasNext);
    }

    @Transactional(readOnly = true)
    public UnreadCountResponse unreadCount(long userId) {
        return new UnreadCountResponse(notificationRepository.countByUserIdAndReadFalse(userId));
    }

    /**
     * 알림 하나를 읽음으로. 이미 읽은 알림이어도 성공이다.
     *
     * @throws BusinessException NOTIFICATION_NOT_FOUND: 없거나 남의 알림
     */
    @Transactional
    public void read(long userId, long notificationId) {
        notificationRepository.findByIdAndUserId(notificationId, userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOTIFICATION_NOT_FOUND))
                .markRead();
    }

    /** 내 알림을 모두 읽음으로. 안 읽은 알림이 없어도 성공이다. */
    @Transactional
    public void readAll(long userId) {
        notificationRepository.markAllRead(userId);
    }
}
