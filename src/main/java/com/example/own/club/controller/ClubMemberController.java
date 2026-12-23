package com.example.own.club.controller;

import com.example.own.club.dto.ClubJoinResponse;
import com.example.own.club.service.ClubJoinService;
import com.example.own.club.service.ClubLeaveService;
import com.example.own.global.security.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 클럽 가입과 나가기 (contracts/api/09-club.md). 가입하거나 나가는 사람은 늘 토큰의 사용자다. */
@RestController
public class ClubMemberController {

    private final ClubJoinService joinService;
    private final ClubLeaveService leaveService;

    ClubMemberController(ClubJoinService joinService, ClubLeaveService leaveService) {
        this.joinService = joinService;
        this.leaveService = leaveService;
    }

    /** 가입 또는 가입 신청. 새로 가입하거나 신청하면 201, 이미 멤버거나 신청 중이면 200과 지금 상태를 준다. */
    @PostMapping("/v1/clubs/{clubId}/members")
    public ResponseEntity<ClubJoinResponse> join(@PathVariable long clubId, @CurrentUser Long userId) {
        ClubJoinResponse.Outcome outcome = joinService.join(clubId, userId);
        return ResponseEntity.status(outcome.created() ? HttpStatus.CREATED : HttpStatus.OK).body(outcome.body());
    }

    /** 나가기. 클럽장은 나갈 수 없다. */
    @DeleteMapping("/v1/clubs/{clubId}/members/me")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void leave(@PathVariable long clubId, @CurrentUser Long userId) {
        leaveService.leave(clubId, userId);
    }
}
