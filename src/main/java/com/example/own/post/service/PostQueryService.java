package com.example.own.post.service;

import com.example.own.attendance.dto.AttendanceSummary;
import com.example.own.attendance.service.AttendanceRates;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.post.domain.Post;
import com.example.own.post.dto.PostDetailResponse;
import com.example.own.post.dto.PostParticipantResponse;
import com.example.own.post.repository.PostRepository;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 모집글 조회 (FR-POST-06). */
@Service
public class PostQueryService {

    private final PostRepository posts;
    private final PostDetailAssembler assembler;
    private final Clock clock;
    private final AttendanceRates attendanceRates;

    PostQueryService(PostRepository posts, PostDetailAssembler assembler, Clock clock,
                     AttendanceRates attendanceRates) {
        this.posts = posts;
        this.assembler = assembler;
        this.clock = clock;
        this.attendanceRates = attendanceRates;
    }

    /**
     * 모집글 상세. 삭제된 글(DB에서 지워진 글)은 POST_NOT_FOUND, 모집 취소된 글은 CANCELLED로 조회된다.
     *
     * @param viewerId 보는 사람. 로그인하지 않았으면 null
     */
    @Transactional(readOnly = true)
    public PostDetailResponse detail(long postId, Long viewerId) {
        Post post = posts.findById(postId).orElseThrow(() -> new BusinessException(ErrorCode.POST_NOT_FOUND));
        return assembler.assemble(post, viewerId, clock.instant());
    }

    /**
     * 참가자 목록. 로그인 없이 볼 수 있고, 작성자(맨 앞)와 확정 참가자의 최소 정보만 준다 (FR-JOIN-06).
     * 성별·나이·활동 지역 같은 공개 범위(BR-16) 대상 정보는 응답에 없어서 숨길 것이 없다.
     * 모집글 작성자가 보면 사람마다 출석률도 준다 (PRD v2 BR-67).
     *
     * @param viewerId 보는 사람. 로그인하지 않았으면 null
     */
    @Transactional(readOnly = true)
    public List<PostParticipantResponse> participants(long postId, Long viewerId) {
        Post post = posts.findById(postId).orElseThrow(() -> new BusinessException(ErrorCode.POST_NOT_FOUND));
        List<PostDetailResponse.Participant> participants = assembler.participants(post);
        boolean forAuthor = post.getAuthorId().equals(viewerId);
        Map<Long, AttendanceSummary> rates = forAuthor
                ? attendanceRates.of(participants.stream().map(PostDetailResponse.Participant::userId).toList())
                : Map.of();
        return participants.stream()
                .map(p -> new PostParticipantResponse(p.userId(), p.nickname(), p.profileImageUrl(), p.isAuthor(),
                        forAuthor ? rates.getOrDefault(p.userId(), AttendanceSummary.NONE) : null))
                .toList();
    }
}
