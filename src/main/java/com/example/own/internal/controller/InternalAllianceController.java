package com.example.own.internal.controller;

import com.example.own.internal.dto.AllianceChatMembershipResponse;
import com.example.own.internal.dto.InternalAllianceSummaryResponse;
import com.example.own.internal.service.InternalAllianceService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Nest 전용 연합 채팅방 내부 API (contracts/api/07-server-to-server.md). X-Internal-Token으로만 부른다. */
@RestController
public class InternalAllianceController {

    private final InternalAllianceService service;

    InternalAllianceController(InternalAllianceService service) {
        this.service = service;
    }

    /** 연합 방 입장·재연결·메시지 전송 때 최신 권한 확인 */
    @GetMapping("/internal/v1/alliances/{allianceId}/chat-membership")
    public AllianceChatMembershipResponse chatMembership(@PathVariable long allianceId, @RequestParam long userId) {
        return service.chatMembership(allianceId, userId);
    }

    /** 채팅방 목록의 연합 정보 */
    @GetMapping("/internal/v1/alliances/{allianceId}/summary")
    public InternalAllianceSummaryResponse summary(@PathVariable long allianceId) {
        return service.summary(allianceId);
    }
}
