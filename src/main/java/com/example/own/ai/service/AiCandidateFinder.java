package com.example.own.ai.service;

import com.example.own.user.domain.Sport;
import com.example.own.user.domain.Level;
import com.example.own.grade.service.OwnLevels;
import com.example.own.attendance.service.AttendanceRates;
import com.example.own.block.service.BlockQuery;
import com.example.own.club.service.ClubPostAccess;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.participation.service.SportLevels;
import com.example.own.post.domain.JoinApplicant;
import com.example.own.post.domain.JoinCheck;
import com.example.own.post.domain.Post;
import com.example.own.post.dto.PostSummaryResponse;
import com.example.own.post.repository.PostRepository;
import com.example.own.post.repository.PostSearchRepository;
import com.example.own.post.repository.PostSearchRepository.RegionScope;
import com.example.own.post.service.PostSummaryAssembler;
import com.example.own.user.domain.Region;
import com.example.own.user.domain.User;
import com.example.own.user.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * AI 챗봇 추천의 1차 필터 (PRD BR-24). 모집 중이고, 차단 관계가 없고, 이 사용자가 참가할 수 있는 글 중
 * 일정이 가까운 순으로 최대 20개를 고른다. 종목이 기타인 글도 포함한다.
 * 활동 지역의 글을 먼저 채우고, 20개가 안 되면 다른 지역 글을 일정이 가까운 순으로 채운다. 활동 지역이 없으면 전국이다.
 * 참가할 수 있는지는 참가 신청과 같은 JoinCheck로 본다. DB는 여기서만 읽고, AI를 부르는 동안에는 트랜잭션을 잡지 않는다.
 */
@Component
public class AiCandidateFinder {

    public static final int MAX_CANDIDATES = 20;

    /** 한 번에 읽는 글 수와 최대로 훑는 글 수. 참가할 수 없는 글이 많아도 요청이 끝없이 길어지지 않게 한다 */
    static final int BATCH = 100;
    static final int MAX_SCAN = 1000;

    private final OwnLevels ownLevels;
    private final PostSearchRepository search;
    private final PostRepository posts;
    private final UserRepository users;
    private final BlockQuery blocks;
    private final SportLevels sportLevels;
    private final PostSummaryAssembler assembler;
    private final Clock clock;
    private final ClubPostAccess clubAccess;
    private final AttendanceRates attendanceRates;

    AiCandidateFinder(PostSearchRepository search, PostRepository posts, UserRepository users, BlockQuery blocks, SportLevels sportLevels,
                      PostSummaryAssembler assembler, Clock clock, ClubPostAccess clubAccess,
                      AttendanceRates attendanceRates,
            OwnLevels ownLevels) {
        this.ownLevels = ownLevels;
        this.attendanceRates = attendanceRates;
        this.clubAccess = clubAccess;
        this.search = search;
        this.posts = posts;
        this.users = users;
        this.blocks = blocks;
        this.sportLevels = sportLevels;
        this.assembler = assembler;
        this.clock = clock;
    }

    /** @throws BusinessException USER_NOT_FOUND: 토큰은 맞지만 그 회원이 DB에 없을 때 */
    @Transactional(readOnly = true)
    public List<AiRecommender.Candidate> find(long userId) {
        User user = users.findById(userId).orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        Instant now = clock.instant();
        Set<Long> excludedAuthors = blocks.relatedUserIds(userId);
        List<Region> regions = List.copyOf(user.getRegions());

        List<AiRecommender.Candidate> found = new ArrayList<>();
        collect(found, user, regions, RegionScope.INSIDE, excludedAuthors, now);
        collect(found, user, regions, RegionScope.OUTSIDE, excludedAuthors, now);
        return found;
    }

    /** 그 범위의 글을 일정이 가까운 순으로 훑어 참가할 수 있는 글을 found에 더한다. 범위마다 최대 MAX_SCAN개를 훑는다 */
    private void collect(List<AiRecommender.Candidate> found, User user, List<Region> regions, RegionScope scope,
                         Set<Long> excludedAuthors, Instant now) {
        long userId = user.getId();
        ClubPostAccess.Standing standing = clubAccess.standingOf(userId);
        Integer attendanceRate = attendanceRates.of(userId).rate();
        Map<Sport, Level> applied = ownLevels.appliedOf(userId);
        for (int offset = 0; offset < MAX_SCAN && found.size() < MAX_CANDIDATES; offset += BATCH) {
            List<Post> batch = search.openPostsByStart(userId, regions, scope, excludedAuthors, now, offset, BATCH);
            for (Post post : batch) {
                Level selfLevel = sportLevels.levelOf(userId, post.getSport(), post.getSportOther()).orElse(null);
                JoinApplicant applicant = new JoinApplicant(userId, user.getGender(), user.getBirthDate(),
                        selfLevel, applied.getOrDefault(post.getSport(), selfLevel),
                        attendanceRate, excludedAuthors.contains(post.getAuthorId()),
                        standing.membersOnlyClubIds(), standing.kickedClubIds());
                if (JoinCheck.blockedBy(post, applicant, now).isEmpty()) {
                    found.add(candidate(post));
                    if (found.size() == MAX_CANDIDATES) {
                        break;
                    }
                }
            }
            if (batch.size() < BATCH) {
                break;
            }
        }
    }

    /** 응답에 넣을 모집글 정보. AI가 쓴 것이 아니라 DB 값이다. 후보에 있는 글 ID만 넘긴다. */
    @Transactional(readOnly = true)
    public List<PostSummaryResponse> summaries(List<Long> postIds) {
        if (postIds.isEmpty()) {
            return List.of();
        }
        Instant now = clock.instant();
        Map<Long, Post> byId = posts.findAllById(postIds).stream()
                .collect(Collectors.toMap(Post::getId, Function.identity()));
        // 받은 순서를 지킨다. 그 사이에 지워진 글은 건너뛴다
        List<Post> ordered = postIds.stream().map(byId::get).filter(java.util.Objects::nonNull).toList();
        return assembler.summaries(ordered, now);
    }

    private static AiRecommender.Candidate candidate(Post post) {
        return new AiRecommender.Candidate(post.getId(), post.getTitle(), post.getSport(), post.getSportOther(),
                post.getRegion(), post.getPlace(), post.getStartAt(), post.getEndAt(), post.getCapacity(),
                post.getConfirmedCount(), post.getConditions(), post.getDescription());
    }
}
