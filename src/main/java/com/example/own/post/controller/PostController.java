package com.example.own.post.controller;

import com.example.own.global.security.CurrentUser;
import com.example.own.post.dto.PostCreateRequest;
import com.example.own.global.page.PageResponse;
import com.example.own.post.domain.PostSearchCriteria;
import com.example.own.post.domain.PostSort;
import com.example.own.post.domain.PostStatusFilter;
import com.example.own.post.domain.TimeSlot;
import com.example.own.post.dto.PostCancelRequest;
import com.example.own.post.dto.PostSummaryResponse;
import com.example.own.post.service.PostListService;
import com.example.own.user.domain.Level;
import com.example.own.user.domain.Region;
import com.example.own.user.domain.Sport;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.RequestParam;
import com.example.own.post.dto.PostDetailResponse;
import com.example.own.post.dto.PostExtendRequest;
import com.example.own.post.dto.PostParticipantResponse;
import com.example.own.post.dto.PostScheduleRequest;
import com.example.own.post.dto.PostScheduleResponse;
import com.example.own.post.dto.PostUpdateRequest;
import com.example.own.post.service.PostEditService;
import com.example.own.post.service.PostExtendService;
import com.example.own.post.service.PostScheduleService;
import com.example.own.post.service.PostCreateService;
import com.example.own.post.service.PostQueryService;
import com.example.own.post.service.PostRemoveService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.multipart.MultipartFile;
import com.example.own.post.dto.PostImageResponse;
import com.example.own.post.service.PostImageService;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 모집글 (contracts/api/03-posts.md). */
@RestController
public class PostController {

    private final PostCreateService createService;
    private final PostQueryService queryService;
    private final PostEditService editService;
    private final PostScheduleService scheduleService;
    private final PostExtendService extendService;
    private final PostRemoveService removeService;
    private final PostListService listService;
    private final PostImageService imageService;

    public PostController(PostCreateService createService, PostQueryService queryService,
                          PostEditService editService, PostScheduleService scheduleService,
                          PostExtendService extendService,
                          PostRemoveService removeService, PostListService listService,
                          PostImageService imageService) {
        this.createService = createService;
        this.queryService = queryService;
        this.editService = editService;
        this.scheduleService = scheduleService;
        this.extendService = extendService;
        this.removeService = removeService;
        this.listService = listService;
        this.imageService = imageService;
    }

    /** 모집글 작성. 회원만 쓸 수 있다. 작성자는 토큰의 사용자다. */
    @PostMapping("/v1/posts")
    @ResponseStatus(HttpStatus.CREATED)
    public PostDetailResponse create(@CurrentUser Long userId, @Valid @RequestBody PostCreateRequest request) {
        return createService.create(userId, request);
    }

    /** 모집글 사진 올리기. multipart/form-data, 파일 필드 이름은 file. 받은 주소를 작성·수정의 imageUrls에 넣는다. */
    @PostMapping("/v1/posts/images")
    @ResponseStatus(HttpStatus.CREATED)
    public PostImageResponse uploadImage(@CurrentUser Long userId,
                                         @RequestPart(name = "file", required = false) MultipartFile file) {
        return imageService.upload(userId, file);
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

    /** 모집 연장. 마감만 미룬다. 마감 시간을 따로 정한 글만 되고, 시작 시간까지 미룰 수 있다. */
    @PostMapping("/v1/posts/{postId}/extend")
    public PostDetailResponse extend(@PathVariable long postId, @CurrentUser Long userId,
                                     @Valid @RequestBody PostExtendRequest request) {
        return extendService.extend(postId, userId, request.deadlineAt().toInstant());
    }

    /** 모집글 삭제. 작성자만, 모임 시작 전이고 참가자가 없을 때만 된다. DB에서 실제로 지운다. */
    @DeleteMapping("/v1/posts/{postId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable long postId, @CurrentUser Long userId) {
        removeService.delete(postId, userId);
    }

    /** 모집 취소. 작성자만, 모임 시작 전이고 참가자가 있을 때 쓴다. 본문(reason)은 생략해도 된다. */
    @PostMapping("/v1/posts/{postId}/cancel")
    public PostDetailResponse cancel(@PathVariable long postId, @CurrentUser Long userId,
                                     @Valid @RequestBody(required = false) PostCancelRequest request) {
        return removeService.cancel(postId, userId, request == null ? null : request.reason());
    }

    /** 참가자 목록. 로그인 없이 볼 수 있고, 작성자와 확정 참가자의 최소 정보만 준다. 작성자가 보면 출석률도 준다. */
    @GetMapping("/v1/posts/{postId}/participants")
    public List<PostParticipantResponse> participants(@PathVariable long postId,
                                                      @CurrentUser(required = false) Long userId) {
        return queryService.participants(postId, userId);
    }

    /**
     * 모집글 목록·검색. 로그인 없이 볼 수 있다. 쉼표로 구분한 여러 값(region, sport, timeSlot)을 받는다.
     * 기본은 모집 중인 글을 최신순으로 20개씩이다. 로그인했으면 나와 차단 관계인 사람의 글은 빠진다.
     */
    @GetMapping("/v1/posts")
    public PageResponse<PostSummaryResponse> list(
            @CurrentUser(required = false) Long userId,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) List<Region> region,
            @RequestParam(required = false) List<Sport> sport,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateTo,
            @RequestParam(required = false) List<TimeSlot> timeSlot,
            @RequestParam(required = false) Level level,
            @RequestParam(defaultValue = "OPEN") PostStatusFilter status,
            @RequestParam(defaultValue = "LATEST") PostSort sort,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "" + PostListService.DEFAULT_SIZE) int size) {
        return listService.list(new PostSearchCriteria(q, region, sport, dateFrom, dateTo, timeSlot, level, status, sort, page, size), userId);
    }

    /** 홈의 인기 모집글. 모집 중인 글을 확정 인원 / 정원 비율이 높은 순으로, 같으면 일정이 가까운 순으로 준다. 로그인했으면 내 활동 지역의 글 중에서 주고(활동 지역이 없으면 전국) 나와 차단 관계인 사람의 글은 빠진다. 없으면 빈 배열이다 (BR-24a). */
    @GetMapping("/v1/posts/popular")
    public List<PostSummaryResponse> popular(@CurrentUser(required = false) Long userId,
                                             @RequestParam(defaultValue = "" + PostListService.DEFAULT_POPULAR_SIZE) int size) {
        return listService.popular(size, userId);
    }

    /** 홈의 팔로잉 모집글. 회원만. 내가 팔로우한 사람들의 모집 중인 글을 최신순으로 준다. 없으면 빈 배열이다. */
    @GetMapping("/v1/posts/following")
    public PageResponse<PostSummaryResponse> following(@CurrentUser Long userId,
                                                       @RequestParam(defaultValue = "0") int page,
                                                       @RequestParam(defaultValue = "" + PostListService.DEFAULT_SIZE) int size) {
        return listService.following(userId, page, size);
    }

    /** 그 사람이 주최한 모임. 로그인 없이 볼 수 있고, 모집 취소된 글은 뺀다. 시작 시간이 늦은 순이다. 나와 차단 관계인 사람이면 빈 목록이다. */
    @GetMapping("/v1/users/{userId}/hosted-posts")
    public PageResponse<PostSummaryResponse> hostedPosts(@PathVariable long userId,
                                                         @CurrentUser(required = false) Long viewerId,
                                                         @RequestParam(defaultValue = "0") int page,
                                                         @RequestParam(defaultValue = "" + PostListService.DEFAULT_SIZE) int size) {
        return listService.hosted(userId, page, size, viewerId);
    }
}
