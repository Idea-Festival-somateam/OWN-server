package com.example.own.internal.controller;

import com.example.own.internal.dto.DirectChatPermissionResponse;
import com.example.own.internal.dto.InternalNotificationRequest;
import com.example.own.internal.dto.InternalNotificationResponse;
import com.example.own.internal.service.InternalChatService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Nest 전용 1:1 채팅 권한·메시지 요청 알림 (contracts/api/07-server-to-server.md). X-Internal-Token으로만 부른다. */
@RestController
public class InternalChatController {

    private final InternalChatService internalChatService;

    public InternalChatController(InternalChatService internalChatService) {
        this.internalChatService = internalChatService;
    }

    @GetMapping("/internal/v1/direct-chat/permission")
    public DirectChatPermissionResponse permission(@RequestParam long userId, @RequestParam long targetUserId) {
        return internalChatService.permission(userId, targetUserId);
    }

    @PostMapping("/internal/v1/notifications")
    @ResponseStatus(HttpStatus.CREATED)
    public InternalNotificationResponse createNotification(@Valid @RequestBody InternalNotificationRequest request) {
        return internalChatService.createNotification(request);
    }
}
