package com.example.own.club.controller;

import com.example.own.club.domain.ClubRole;
import com.example.own.club.dto.ClubDetailResponse;
import com.example.own.club.dto.ClubKickedMemberResponse;
import com.example.own.club.dto.ClubLeaderRequest;
import com.example.own.club.dto.ClubMemberItemResponse;
import com.example.own.club.dto.ClubRoleResponse;
import com.example.own.club.service.ClubManageService;
import com.example.own.club.service.ClubRosterService;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 클럽 멤버 관리와 해체 (contracts/api/09-club.md). 경로의 userId는 대상이고, 요청한 사람은 늘 토큰의 사용자다. */
@RestController
public class ClubManageController {

    /** 이보다 크면 page × size가 int를 넘어서 조회가 실패한다 */
    private static final int MAX_PAGE = Integer.MAX_VALUE / IdCursor.MAX_SIZE;

    private final ClubRosterService rosterService;
    private final ClubManageService manageService;

    ClubManageController(ClubRosterService rosterService, ClubManageService manageService) {
        this.rosterService = rosterService;
        this.manageService = manageService;
    }

    /** 멤버 목록. 클럽 멤버만 본다. */
    @GetMapping("/v1/clubs/{clubId}/members")
    public PageResponse<ClubMemberItemResponse> members(
            @PathVariable long clubId,
            @CurrentUser Long userId,
            @RequestParam(defaultValue = "0") @Min(0) @Max(MAX_PAGE) int page,
            @RequestParam(defaultValue = "" + IdCursor.DEFAULT_SIZE) @Min(1) @Max(IdCursor.MAX_SIZE) int size) {
        return rosterService.members(clubId, userId, page, size);
    }

    /** 강퇴. 나가기(/members/me)는 ClubMemberController가 맡는다. */
    @DeleteMapping("/v1/clubs/{clubId}/members/{targetId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void kick(@PathVariable long clubId, @PathVariable long targetId, @CurrentUser Long userId) {
        manageService.kick(clubId, userId, targetId);
    }

    /** 강퇴 목록. 최근에 강퇴한 순이다. */
    @GetMapping("/v1/clubs/{clubId}/kicked-members")
    public PageResponse<ClubKickedMemberResponse> kickedMembers(
            @PathVariable long clubId,
            @CurrentUser Long userId,
            @RequestParam(defaultValue = "0") @Min(0) @Max(MAX_PAGE) int page,
            @RequestParam(defaultValue = "" + IdCursor.DEFAULT_SIZE) @Min(1) @Max(IdCursor.MAX_SIZE) int size) {
        return rosterService.kickedMembers(clubId, userId, page, size);
    }

    /** 강퇴 목록에서 풀기 */
    @DeleteMapping("/v1/clubs/{clubId}/kicked-members/{targetId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unkick(@PathVariable long clubId, @PathVariable long targetId, @CurrentUser Long userId) {
        manageService.unkick(clubId, userId, targetId);
    }

    /** 운영진 지정 */
    @PutMapping("/v1/clubs/{clubId}/staff/{targetId}")
    public ClubRoleResponse appointStaff(@PathVariable long clubId, @PathVariable long targetId,
                                         @CurrentUser Long userId) {
        return manageService.changeStaff(clubId, userId, targetId, ClubRole.STAFF);
    }

    /** 운영진 해제 */
    @DeleteMapping("/v1/clubs/{clubId}/staff/{targetId}")
    public ClubRoleResponse dismissStaff(@PathVariable long clubId, @PathVariable long targetId,
                                         @CurrentUser Long userId) {
        return manageService.changeStaff(clubId, userId, targetId, ClubRole.MEMBER);
    }

    /** 클럽장 넘기기 */
    @PutMapping("/v1/clubs/{clubId}/leader")
    public ClubDetailResponse handOver(@PathVariable long clubId, @CurrentUser Long userId,
                                       @Valid @RequestBody ClubLeaderRequest request) {
        return manageService.handOver(clubId, userId, request.userId());
    }

    /** 해체 */
    @DeleteMapping("/v1/clubs/{clubId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void disband(@PathVariable long clubId, @CurrentUser Long userId) {
        manageService.disband(clubId, userId);
    }
}
