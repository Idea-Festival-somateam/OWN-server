package com.example.own.internal.controller;

import com.example.own.internal.dto.ChatMembershipResponse;
import com.example.own.internal.dto.InternalPostSummaryResponse;
import com.example.own.internal.service.InternalPostService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Nest 전용 단체 채팅방 내부 API (contracts/api/07-server-to-server.md). X-Internal-Token으로만 부른다.
 * userId 쿼리는 Nest가 보낸 값이라 그대로 쓴다 (.claude/rules/events.md).
 */
@RestController
public class InternalPostController {

    private final InternalPostService internalPostService;

    public InternalPostController(InternalPostService internalPostService) {
        this.internalPostService = internalPostService;
    }

    /** 단체방 입장·재연결·이벤트 수신 때 최신 권한 확인 */
    @GetMapping("/internal/v1/posts/{postId}/chat-membership")
    public ChatMembershipResponse chatMembership(@PathVariable long postId, @RequestParam long userId) {
        return internalPostService.chatMembership(postId, userId);
    }

    /** 채팅방 목록의 모임 정보 */
    @GetMapping("/internal/v1/posts/{postId}/summary")
    public InternalPostSummaryResponse summary(@PathVariable long postId) {
        return internalPostService.summary(postId);
    }
}
