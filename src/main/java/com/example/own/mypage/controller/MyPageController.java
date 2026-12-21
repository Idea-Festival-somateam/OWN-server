package com.example.own.mypage.controller;

import com.example.own.global.page.PageResponse;
import com.example.own.global.security.CurrentUser;
import com.example.own.mypage.domain.ParticipationScope;
import com.example.own.mypage.dto.MyParticipationResponse;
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

    public MyPageController(MyPageService service) {
        this.service = service;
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
}
