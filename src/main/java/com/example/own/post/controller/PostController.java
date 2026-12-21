package com.example.own.post.controller;

import com.example.own.global.security.CurrentUser;
import com.example.own.post.dto.PostCreateRequest;
import com.example.own.post.dto.PostDetailResponse;
import com.example.own.post.service.PostCreateService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 모집글 (contracts/api/03-posts.md). */
@RestController
public class PostController {

    private final PostCreateService createService;

    public PostController(PostCreateService createService) {
        this.createService = createService;
    }

    /** 모집글 작성. 회원만 쓸 수 있다. 작성자는 토큰의 사용자다. */
    @PostMapping("/v1/posts")
    @ResponseStatus(HttpStatus.CREATED)
    public PostDetailResponse create(@CurrentUser Long userId, @Valid @RequestBody PostCreateRequest request) {
        return createService.create(userId, request);
    }
}
