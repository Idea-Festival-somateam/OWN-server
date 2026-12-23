package com.example.own.internal.controller;

import com.example.own.moderation.dto.ChatModerationRequest;
import com.example.own.moderation.dto.ChatModerationResponse;
import com.example.own.moderation.service.ChatModerationService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Nest 전용 단체 채팅 검사 (contracts/api/07-server-to-server.md). X-Internal-Token으로만 부른다. */
@RestController
public class InternalModerationController {

    private final ChatModerationService service;

    InternalModerationController(ChatModerationService service) {
        this.service = service;
    }

    @PostMapping("/internal/v1/moderation/chat-messages")
    public ChatModerationResponse moderate(@Valid @RequestBody ChatModerationRequest request) {
        return service.moderate(request);
    }
}
