package com.example.own.club.controller;

import com.example.own.club.dto.AllianceDecisionResponse;
import com.example.own.club.dto.AllianceRequestCreateRequest;
import com.example.own.club.dto.AllianceRequestDirection;
import com.example.own.club.dto.AllianceRequestResponse;
import com.example.own.club.dto.AllianceResponse;
import com.example.own.club.service.ClubAllianceService;
import com.example.own.global.page.PageResponse;
import com.example.own.global.paging.IdCursor;
import com.example.own.global.security.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 클럽 연합 (contracts/api/09-club.md '연합'). 경로의 clubId는 늘 요청한 클럽장의 클럽이다. */
@RestController
public class ClubAllianceController {

    /** 이보다 크면 page × size가 int를 넘어서 조회가 실패한다 */
    private static final int MAX_PAGE = Integer.MAX_VALUE / IdCursor.MAX_SIZE;

    private final ClubAllianceService service;

    ClubAllianceController(ClubAllianceService service) {
        this.service = service;
    }

    /** 연합 클럽 목록. 로그인하지 않아도 본다. */
    @GetMapping("/v1/clubs/{clubId}/alliances")
    public PageResponse<AllianceResponse> list(
            @PathVariable long clubId,
            @RequestParam(defaultValue = "0") @Min(0) @Max(MAX_PAGE) int page,
            @RequestParam(defaultValue = "" + IdCursor.DEFAULT_SIZE) @Min(1) @Max(IdCursor.MAX_SIZE) int size) {
        return service.list(clubId, page, size);
    }

    /** 연합 풀기 */
    @DeleteMapping("/v1/clubs/{clubId}/alliances/{allianceId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void end(@PathVariable long clubId, @PathVariable long allianceId, @CurrentUser Long userId) {
        service.end(clubId, allianceId, userId);
    }

    /** 연합 요청 보내기 */
    @PostMapping("/v1/clubs/{clubId}/alliance-requests")
    @ResponseStatus(HttpStatus.CREATED)
    public AllianceRequestResponse request(@PathVariable long clubId, @CurrentUser Long userId,
                                           @Valid @RequestBody AllianceRequestCreateRequest request) {
        return service.request(clubId, userId, request.targetClubId());
    }

    /** 받은 요청이나 보낸 요청 목록 */
    @GetMapping("/v1/clubs/{clubId}/alliance-requests")
    public PageResponse<AllianceRequestResponse> requests(
            @PathVariable long clubId,
            @CurrentUser Long userId,
            @RequestParam(defaultValue = "RECEIVED") AllianceRequestDirection direction,
            @RequestParam(defaultValue = "0") @Min(0) @Max(MAX_PAGE) int page,
            @RequestParam(defaultValue = "" + IdCursor.DEFAULT_SIZE) @Min(1) @Max(IdCursor.MAX_SIZE) int size) {
        return service.requests(clubId, userId, direction, page, size);
    }

    /** 연합 수락 */
    @PostMapping("/v1/clubs/{clubId}/alliance-requests/{requestId}/accept")
    public AllianceDecisionResponse accept(@PathVariable long clubId, @PathVariable long requestId,
                                           @CurrentUser Long userId) {
        return service.accept(clubId, requestId, userId);
    }

    /** 연합 거절 */
    @PostMapping("/v1/clubs/{clubId}/alliance-requests/{requestId}/reject")
    public AllianceDecisionResponse reject(@PathVariable long clubId, @PathVariable long requestId,
                                           @CurrentUser Long userId) {
        return service.reject(clubId, requestId, userId);
    }
}
