package com.example.own.mypage.controller;

import com.example.own.global.page.PageResponse;
import com.example.own.global.security.CurrentUser;
import com.example.own.mypage.domain.ParticipationScope;
import com.example.own.mypage.dto.MyParticipationResponse;
import com.example.own.global.paging.CursorResponse;
import com.example.own.global.paging.IdCursor;
import com.example.own.mypage.dto.ActivityResponse;
import com.example.own.mypage.service.ActivityService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import com.example.own.mypage.service.MyPageService;
import com.example.own.post.domain.PostStatus;
import com.example.own.post.dto.PostSummaryResponse;
import com.example.own.post.service.PostListService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 마이페이지 (contracts/api/05-mypage-notification.md). 회원만 쓸 수 있고 토큰의 사용자 것만 준다. */
@RestController
public class MyPageController {

    private final MyPageService service;
    private final ActivityService activityService;

    public MyPageController(MyPageService service, ActivityService activityService) {
        this.service = service;
        this.activityService = activityService;
    }

    /** 내 모집글. status를 생략하면 모집 취소까지 전부다. 시작 시간이 늦은 순이다. */
    @GetMapping("/v1/me/posts")
    public PageResponse<PostSummaryResponse> posts(
            @CurrentUser Long userId,
            @RequestParam(required = false) PostStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "" + PostListService.DEFAULT_SIZE) int size) {
        return service.myPosts(userId, status, page, size);
    }

    /** 내 참가 모임. scope 기본은 UPCOMING이다. */
    @GetMapping("/v1/me/participations")
    public PageResponse<MyParticipationResponse> participations(
            @CurrentUser Long userId,
            @RequestParam(defaultValue = "UPCOMING") ParticipationScope scope,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "" + PostListService.DEFAULT_SIZE) int size) {
        return service.myParticipations(userId, scope, page, size);
    }

    /** 내 활동 내역. 최신순이고 커서로 넘긴다. 삭제된 모집글의 내역은 없다. */
    @GetMapping("/v1/me/activities")
    public CursorResponse<ActivityResponse> activities(
            @CurrentUser Long userId,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "" + IdCursor.DEFAULT_SIZE) @Min(1) @Max(IdCursor.MAX_SIZE) int size) {
        return activityService.myActivities(userId, cursor, size);
    }
}
