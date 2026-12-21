package com.example.own.notification.controller;

import com.example.own.global.paging.CursorResponse;
import com.example.own.global.paging.IdCursor;
import com.example.own.global.security.CurrentUser;
import com.example.own.notification.dto.NotificationResponse;
import com.example.own.notification.dto.UnreadCountResponse;
import com.example.own.notification.service.NotificationService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 알림 목록·안 읽은 수·읽음 처리 (contracts/api/05-mypage-notification.md). 모두 회원만, 본인 알림만. */
@RestController
public class NotificationController {

    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @GetMapping("/v1/notifications")
    public CursorResponse<NotificationResponse> list(
            @CurrentUser Long userId,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "" + IdCursor.DEFAULT_SIZE) @Min(1) @Max(IdCursor.MAX_SIZE) int size) {
        return notificationService.list(userId, cursor, size);
    }

    @GetMapping("/v1/notifications/unread-count")
    public UnreadCountResponse unreadCount(@CurrentUser Long userId) {
        return notificationService.unreadCount(userId);
    }

    @PatchMapping("/v1/notifications/{notificationId}/read")
    public ResponseEntity<Void> read(@CurrentUser Long userId, @PathVariable long notificationId) {
        notificationService.read(userId, notificationId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/v1/notifications/read-all")
    public ResponseEntity<Void> readAll(@CurrentUser Long userId) {
        notificationService.readAll(userId);
        return ResponseEntity.noContent().build();
    }
}
