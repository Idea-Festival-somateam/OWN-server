package com.example.own.club.controller;

import com.example.own.club.dto.ClubJoinApproveResponse;
import com.example.own.club.dto.ClubJoinRejectResponse;
import com.example.own.club.dto.ClubJoinRequestItemResponse;
import com.example.own.club.service.ClubJoinRequestService;
import com.example.own.global.page.PageResponse;
import com.example.own.global.paging.IdCursor;
import com.example.own.global.security.CurrentUser;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 클럽 가입 신청 (contracts/api/09-club.md). 목록, 승인, 거절은 클럽장과 운영진만 할 수 있다. */
@RestController
public class ClubJoinRequestController {

    private final ClubJoinRequestService service;

    ClubJoinRequestController(ClubJoinRequestService service) {
        this.service = service;
    }

    /** 대기 중인 가입 신청 목록. 먼저 신청한 순이다. */
    @GetMapping("/v1/clubs/{clubId}/join-requests")
    public PageResponse<ClubJoinRequestItemResponse> list(
            @PathVariable long clubId,
            @CurrentUser Long userId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "" + IdCursor.DEFAULT_SIZE) @Min(1) @Max(IdCursor.MAX_SIZE) int size) {
        return service.list(clubId, userId, page, size);
    }

    /** 가입 승인. 신청한 사람이 바로 멤버가 된다. */
    @PostMapping("/v1/clubs/{clubId}/join-requests/{requestId}/approve")
    public ClubJoinApproveResponse approve(@PathVariable long clubId, @PathVariable long requestId,
                                           @CurrentUser Long userId) {
        return service.approve(clubId, requestId, userId);
    }

    /** 가입 거절 */
    @PostMapping("/v1/clubs/{clubId}/join-requests/{requestId}/reject")
    public ClubJoinRejectResponse reject(@PathVariable long clubId, @PathVariable long requestId,
                                         @CurrentUser Long userId) {
        return service.reject(clubId, requestId, userId);
    }

    /** 내 가입 신청 취소 */
    @DeleteMapping("/v1/clubs/{clubId}/join-requests/me")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancelMine(@PathVariable long clubId, @CurrentUser Long userId) {
        service.cancelMine(clubId, userId);
    }
}
