package com.example.own.moderation.controller;

import com.example.own.global.page.PageResponse;
import com.example.own.global.paging.IdCursor;
import com.example.own.global.security.CurrentUser;
import com.example.own.moderation.domain.ReleaseRequestStatus;
import com.example.own.moderation.dto.MyModerationResponse;
import com.example.own.moderation.dto.ReleaseDecisionResponse;
import com.example.own.moderation.dto.ReleaseRequestCreateRequest;
import com.example.own.moderation.dto.ReleaseRequestDetailResponse;
import com.example.own.moderation.dto.ReleaseRequestItemResponse;
import com.example.own.moderation.dto.ReleaseRequestResponse;
import com.example.own.moderation.service.MyModerationService;
import com.example.own.moderation.service.TimeoutReleaseService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 내 타임아웃과 해제 요청 (contracts/api/11-moderation.md) */
@RestController
public class ModerationController {

    private final MyModerationService mine;
    private final TimeoutReleaseService releases;

    ModerationController(MyModerationService mine, TimeoutReleaseService releases) {
        this.mine = mine;
        this.releases = releases;
    }

    @GetMapping("/v1/me/moderation")
    public MyModerationResponse mine(@CurrentUser Long userId) {
        return mine.get(userId);
    }

    /** 클럽장에게 해제 요청 보내기 */
    @PostMapping("/v1/clubs/{clubId}/timeout-release-requests")
    @ResponseStatus(HttpStatus.CREATED)
    public ReleaseRequestResponse request(@PathVariable long clubId, @CurrentUser Long userId,
                                          @Valid @RequestBody ReleaseRequestCreateRequest request) {
        return releases.request(clubId, userId, request.message());
    }

    @GetMapping("/v1/clubs/{clubId}/timeout-release-requests")
    public PageResponse<ReleaseRequestItemResponse> list(
            @PathVariable long clubId,
            @CurrentUser Long userId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "" + IdCursor.DEFAULT_SIZE) @Min(1) @Max(IdCursor.MAX_SIZE) int size) {
        return releases.list(clubId, userId, page, size);
    }

    @GetMapping("/v1/clubs/{clubId}/timeout-release-requests/{requestId}")
    public ReleaseRequestDetailResponse detail(@PathVariable long clubId, @PathVariable long requestId,
                                               @CurrentUser Long userId) {
        return releases.detail(clubId, requestId, userId);
    }

    /** 이 클럽 안에서만 풀기 */
    @PostMapping("/v1/clubs/{clubId}/timeout-release-requests/{requestId}/release")
    public ReleaseDecisionResponse release(@PathVariable long clubId, @PathVariable long requestId,
                                           @CurrentUser Long userId) {
        return releases.decide(clubId, requestId, userId, ReleaseRequestStatus.RELEASED);
    }

    /** 그대로 두기 */
    @PostMapping("/v1/clubs/{clubId}/timeout-release-requests/{requestId}/keep")
    public ReleaseDecisionResponse keep(@PathVariable long clubId, @PathVariable long requestId,
                                        @CurrentUser Long userId) {
        return releases.decide(clubId, requestId, userId, ReleaseRequestStatus.KEPT);
    }
}
