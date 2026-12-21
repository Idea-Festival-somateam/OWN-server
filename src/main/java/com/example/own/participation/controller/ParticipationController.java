package com.example.own.participation.controller;

import com.example.own.global.security.CurrentUser;
import com.example.own.participation.dto.ParticipationCancelResponse;
import com.example.own.participation.dto.ParticipationResponse;
import com.example.own.participation.service.ParticipationCancelService;
import com.example.own.participation.service.ParticipationJoinService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/** 참가 (contracts/api/03-posts.md). */
@RestController
public class ParticipationController {

    private final ParticipationJoinService joinService;
    private final ParticipationCancelService cancelService;

    public ParticipationController(ParticipationJoinService joinService, ParticipationCancelService cancelService) {
        this.joinService = joinService;
        this.cancelService = cancelService;
    }

    /** 참가 신청. 회원만 쓸 수 있고 신청자는 토큰의 사용자다. 새로 확정되면 201, 이미 확정돼 있으면 200. */
    @PostMapping("/v1/posts/{postId}/participations")
    public ResponseEntity<ParticipationResponse> join(@PathVariable long postId, @CurrentUser Long userId) {
        ParticipationResponse.Result result = joinService.join(postId, userId);
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK).body(result.body());
    }

    /** 참가 취소. 내 참가만 취소할 수 있고 마감 시간 전까지만 된다. 이미 취소했으면 200과 현재 상태를 준다. */
    @DeleteMapping("/v1/posts/{postId}/participations/me")
    public ParticipationCancelResponse cancel(@PathVariable long postId, @CurrentUser Long userId) {
        return cancelService.cancel(postId, userId);
    }
}
