package com.example.own.post.controller;

import com.example.own.global.security.CurrentUser;
import com.example.own.post.dto.PostCreateRequest;
import com.example.own.post.dto.PostDetailResponse;
import com.example.own.post.dto.PostScheduleRequest;
import com.example.own.post.dto.PostScheduleResponse;
import com.example.own.post.dto.PostUpdateRequest;
import com.example.own.post.service.PostEditService;
import com.example.own.post.service.PostScheduleService;
import com.example.own.post.service.PostCreateService;
import com.example.own.post.service.PostQueryService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 모집글 (contracts/api/03-posts.md). */
@RestController
public class PostController {

    private final PostCreateService createService;
    private final PostQueryService queryService;
    private final PostEditService editService;
    private final PostScheduleService scheduleService;

    public PostController(PostCreateService createService, PostQueryService queryService,
                          PostEditService editService, PostScheduleService scheduleService) {
        this.createService = createService;
        this.queryService = queryService;
        this.editService = editService;
        this.scheduleService = scheduleService;
    }

    /** 모집글 작성. 회원만 쓸 수 있다. 작성자는 토큰의 사용자다. */
    @PostMapping("/v1/posts")
    @ResponseStatus(HttpStatus.CREATED)
    public PostDetailResponse create(@CurrentUser Long userId, @Valid @RequestBody PostCreateRequest request) {
        return createService.create(userId, request);
    }

    /** 모집글 상세. 로그인 없이도 볼 수 있고, 로그인했으면 내 참가 상태가 함께 나간다. */
    @GetMapping("/v1/posts/{postId}")
    public PostDetailResponse detail(@PathVariable long postId, @CurrentUser(required = false) Long userId) {
        return queryService.detail(postId, userId);
    }

    /** 모집글 수정. 작성자만 할 수 있다. 보낸 필드만 바뀐다. */
    @PatchMapping("/v1/posts/{postId}")
    public PostDetailResponse edit(@PathVariable long postId, @CurrentUser Long userId,
                                   @Valid @RequestBody PostUpdateRequest request) {
        return editService.edit(postId, userId, request);
    }

    /** 일정·장소 변경. 작성자만 할 수 있고, 모임이 종료되기 전까지 가능하다. */
    @PatchMapping("/v1/posts/{postId}/schedule")
    public PostScheduleResponse changeSchedule(@PathVariable long postId, @CurrentUser Long userId,
                                               @Valid @RequestBody PostScheduleRequest request) {
        return scheduleService.change(postId, userId, request);
    }
}
