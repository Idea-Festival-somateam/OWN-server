package com.example.own.club.controller;

import com.example.own.club.dto.ClubSummaryResponse;
import com.example.own.club.dto.MyClubResponse;
import com.example.own.club.dto.MyClubStatus;
import com.example.own.club.service.ClubListService;
import com.example.own.club.service.MyClubService;
import com.example.own.global.page.PageResponse;
import com.example.own.global.paging.IdCursor;
import com.example.own.global.security.CurrentUser;
import com.example.own.user.domain.Region;
import com.example.own.user.domain.Sport;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 클럽 찾기와 내 클럽 (contracts/api/09-club.md). */
@RestController
public class ClubListController {

    /** 이보다 크면 page × size가 int를 넘어서 조회가 실패한다 */
    private static final int MAX_PAGE = Integer.MAX_VALUE / IdCursor.MAX_SIZE;

    private final ClubListService listService;
    private final MyClubService myClubService;

    ClubListController(ClubListService listService, MyClubService myClubService) {
        this.listService = listService;
        this.myClubService = myClubService;
    }

    /** 클럽 목록·이름 검색. 로그인 없이 볼 수 있다. region과 sport는 쉼표로 여러 개를 보낸다. */
    @GetMapping("/v1/clubs")
    public PageResponse<ClubSummaryResponse> list(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) List<Region> region,
            @RequestParam(required = false) List<Sport> sport,
            @RequestParam(defaultValue = "0") @Min(0) @Max(MAX_PAGE) int page,
            @RequestParam(defaultValue = "" + IdCursor.DEFAULT_SIZE) @Min(1) @Max(IdCursor.MAX_SIZE) int size) {
        return listService.list(q, region, sport, page, size);
    }

    /** 내 관심 종목과 활동 지역에 맞는 클럽 */
    @GetMapping("/v1/clubs/recommended")
    public PageResponse<ClubSummaryResponse> recommended(
            @CurrentUser Long userId,
            @RequestParam(defaultValue = "0") @Min(0) @Max(MAX_PAGE) int page,
            @RequestParam(defaultValue = "" + IdCursor.DEFAULT_SIZE) @Min(1) @Max(IdCursor.MAX_SIZE) int size) {
        return listService.recommended(userId, page, size);
    }

    /** 가입한 클럽과 신청 중인 클럽 */
    @GetMapping("/v1/me/clubs")
    public PageResponse<MyClubResponse> mine(
            @CurrentUser Long userId,
            @RequestParam(defaultValue = "JOINED") MyClubStatus status,
            @RequestParam(defaultValue = "0") @Min(0) @Max(MAX_PAGE) int page,
            @RequestParam(defaultValue = "" + IdCursor.DEFAULT_SIZE) @Min(1) @Max(IdCursor.MAX_SIZE) int size) {
        return myClubService.list(userId, status, page, size);
    }
}
