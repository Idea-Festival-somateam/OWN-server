package com.example.own.review.controller;

import com.example.own.global.security.CurrentUser;
import com.example.own.review.dto.GameResultResponse;
import com.example.own.review.dto.MvpVoteRequest;
import com.example.own.review.dto.MvpVoteResponse;
import com.example.own.review.dto.ReviewRequest;
import com.example.own.review.dto.ReviewSheetResponse;
import com.example.own.review.dto.ReviewTargetResponse;
import com.example.own.review.service.GameResultService;
import com.example.own.review.service.ReviewService;
import com.example.own.review.service.ReviewWriteService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 활약 평가, MVP 투표, 댓글, 경기 결과 (contracts/api/10-game-record.md). 요청한 사람은 늘 토큰의 사용자다. */
@RestController
@RequestMapping("/v1/posts/{postId}")
public class ReviewController {

    private final ReviewService reviews;
    private final ReviewWriteService writer;
    private final GameResultService results;

    ReviewController(ReviewService reviews, ReviewWriteService writer, GameResultService results) {
        this.writer = writer;
        this.reviews = reviews;
        this.results = results;
    }

    @GetMapping("/reviews")
    public ReviewSheetResponse sheet(@PathVariable long postId, @CurrentUser Long userId) {
        return reviews.sheet(postId, userId);
    }

    @PutMapping("/reviews/{targetId}")
    public ReviewTargetResponse write(@PathVariable long postId, @PathVariable long targetId,
                                      @CurrentUser Long userId, @Valid @RequestBody ReviewRequest request) {
        return writer.write(postId, userId, targetId, request);
    }

    @DeleteMapping("/reviews/{targetId}/comment")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteComment(@PathVariable long postId, @PathVariable long targetId, @CurrentUser Long userId) {
        reviews.deleteComment(postId, userId, targetId);
    }

    @PutMapping("/mvp-vote")
    public MvpVoteResponse vote(@PathVariable long postId, @CurrentUser Long userId,
                                @RequestBody MvpVoteRequest request) {
        return reviews.vote(postId, userId, request.userId());
    }

    @GetMapping("/results")
    public GameResultResponse results(@PathVariable long postId, @CurrentUser Long userId) {
        return results.get(postId, userId);
    }
}
