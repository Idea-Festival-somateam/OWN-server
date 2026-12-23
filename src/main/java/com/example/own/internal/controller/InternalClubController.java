package com.example.own.internal.controller;

import com.example.own.internal.dto.ClubChatMembershipResponse;
import com.example.own.internal.dto.InternalClubSummaryResponse;
import com.example.own.internal.service.InternalClubService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Nest 전용 클럽 채팅방 내부 API (contracts/api/07-server-to-server.md). X-Internal-Token으로만 부른다.
 * userId 쿼리는 Nest가 보낸 값이라 그대로 쓴다 (.claude/rules/events.md).
 */
@RestController
public class InternalClubController {

    private final InternalClubService internalClubService;

    InternalClubController(InternalClubService internalClubService) {
        this.internalClubService = internalClubService;
    }

    /** 클럽 방 입장·재연결·메시지 전송 때 최신 권한 확인 */
    @GetMapping("/internal/v1/clubs/{clubId}/chat-membership")
    public ClubChatMembershipResponse chatMembership(@PathVariable long clubId, @RequestParam long userId) {
        return internalClubService.chatMembership(clubId, userId);
    }

    /** 채팅방 목록의 클럽 정보 */
    @GetMapping("/internal/v1/clubs/{clubId}/summary")
    public InternalClubSummaryResponse summary(@PathVariable long clubId) {
        return internalClubService.summary(clubId);
    }
}
