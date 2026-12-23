package com.example.own.recommendation.service;

import com.example.own.grade.service.OwnLevels;
import com.example.own.attendance.service.AttendanceRates;
import com.example.own.block.service.BlockQuery;
import com.example.own.club.service.ClubPostAccess;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.global.error.ErrorResponse.Detail;
import com.example.own.global.page.PageResponse;
import com.example.own.post.domain.JoinApplicant;
import com.example.own.post.domain.JoinCheck;
import com.example.own.post.domain.Post;
import com.example.own.post.dto.PostSummaryResponse;
import com.example.own.post.repository.PostSearchRepository;
import com.example.own.post.service.PostListService;
import com.example.own.post.service.PostSummaryAssembler;
import com.example.own.recommendation.domain.RecommendationScore;
import com.example.own.recommendation.domain.RecommendationSort;
import com.example.own.recommendation.dto.RecommendationResponse;
import com.example.own.user.domain.Level;
import com.example.own.user.domain.Sport;
import com.example.own.user.domain.SportPreference;
import com.example.own.user.domain.User;
import com.example.own.user.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 조건 추천 (FR-REC-01~03, BR-23). 회원만 쓴다.
 * <ul>
 *   <li>후보: 내 활동 지역과 관심 종목이 모두 맞는 모집 중인 글 (서버 시간 기준)</li>
 *   <li>제외: 종목이 기타인 글, 내가 쓴 글, 참가 조건에 안 맞는 글, 차단 관계인 사람의 글</li>
 *   <li>참가 조건은 참가 신청과 같은 {@link JoinCheck}로 본다</li>
 *   <li>점수와 정렬은 {@link RecommendationScore}, {@link RecommendationSort}</li>
 * </ul>
 * 활동 지역이나 관심 종목이 비어 있으면 후보가 없어서 빈 결과다. 후보는 한 번에 읽어 메모리에서 점수를 매기고 나눠 준다.
 */
@Service
public class RecommendationService {

    private final OwnLevels ownLevels;
    private final PostSearchRepository search;
    private final UserRepository users;
    private final BlockQuery blocks;
    private final PostSummaryAssembler assembler;
    private final Clock clock;
    private final ClubPostAccess clubAccess;
    private final AttendanceRates attendanceRates;

    RecommendationService(PostSearchRepository search, UserRepository users, BlockQuery blocks,
                          PostSummaryAssembler assembler, Clock clock,
                          ClubPostAccess clubAccess, AttendanceRates attendanceRates,
            OwnLevels ownLevels) {
        this.ownLevels = ownLevels;
        this.attendanceRates = attendanceRates;
        this.clubAccess = clubAccess;
        this.search = search;
        this.users = users;
        this.blocks = blocks;
        this.assembler = assembler;
        this.clock = clock;
    }

    /** @param userId 인증 토큰에서 꺼낸 사용자 ID */
    @Transactional(readOnly = true)
    public PageResponse<RecommendationResponse> recommend(long userId, RecommendationSort sort, int page, int size) {
        if (page < 0) {
            throw invalid("page");
        }
        if (size < 1 || size > PostListService.MAX_SIZE) {
            throw invalid("size");
        }
        User user = users.findById(userId).orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        Instant now = clock.instant();

        // 종목이 기타인 글은 후보가 아니다. 관심 종목의 기타(OTHER)는 모집글 종목 이름까지 같아야 해서 추천하지 않는다.
        Map<Sport, Level> levels = new EnumMap<>(Sport.class);
        for (SportPreference preference : user.getSports()) {
            if (preference.getSport() != Sport.OTHER) {
                levels.putIfAbsent(preference.getSport(), preference.getLevel());
            }
        }
        if (user.getRegions().isEmpty() || levels.isEmpty()) {
            return PageResponse.of(List.of(), page, size, 0);
        }

        Set<Long> excludedAuthors = blocks.relatedUserIds(userId);
        List<Post> candidates = search.recommendationCandidates(
                Set.copyOf(user.getRegions()), levels.keySet(), userId, excludedAuthors, now);

        ClubPostAccess.Standing standing = clubAccess.standingOf(userId);
        Integer attendanceRate = attendanceRates.of(userId).rate();
        Map<Sport, Level> applied = ownLevels.appliedOf(userId);
        List<Scored> scored = candidates.stream()
                .map(post -> Map.entry(post, applicant(user, levels.get(post.getSport()),
                        applied.getOrDefault(post.getSport(), levels.get(post.getSport())), attendanceRate,
                        excludedAuthors.contains(post.getAuthorId()), standing)))
                .filter(entry -> JoinCheck.blockedBy(entry.getKey(), entry.getValue(), now).isEmpty())
                .map(entry -> new Scored(entry.getKey(), RecommendationScore.of(entry.getKey(),
                        entry.getValue().levelFor(entry.getKey().getConditions().levelBasis()),
                        user.getPreferredTimes())))
                .sorted(comparator(sort))
                .toList();

        int from = (int) Math.min((long) page * size, scored.size());
        List<Scored> pageItems = scored.subList(from, Math.min(from + size, scored.size()));
        List<PostSummaryResponse> summaries = assembler.summaries(pageItems.stream().map(Scored::post).toList(), now);
        Map<Long, PostSummaryResponse> byId = summaries.stream()
                .collect(Collectors.toMap(PostSummaryResponse::postId, s -> s));
        List<RecommendationResponse> content = pageItems.stream()
                .filter(item -> byId.containsKey(item.post().getId()))
                .map(item -> new RecommendationResponse(byId.get(item.post().getId()), item.score().score(),
                        new RecommendationResponse.Matched(item.score().level(), item.score().dayType(),
                                item.score().timeSlot())))
                .toList();
        return PageResponse.of(content, page, size, scored.size());
    }

    private static JoinApplicant applicant(User user, Level level, Level ownLevel, Integer attendanceRate,
                                           boolean blockedWithAuthor, ClubPostAccess.Standing standing) {
        return new JoinApplicant(user.getId(), user.getGender(), user.getBirthDate(), level, ownLevel, attendanceRate,
                blockedWithAuthor, standing.membersOnlyClubIds(), standing.kickedClubIds());
    }

    private static Comparator<Scored> comparator(RecommendationSort sort) {
        Comparator<Scored> startSoon = Comparator.<Scored, Instant>comparing(s -> s.post().getStartAt())
                .thenComparing(s -> s.post().getId());
        return switch (sort) {
            case SCORE -> Comparator.<Scored>comparingInt(s -> -s.score().score()).thenComparing(startSoon);
            case START_SOON -> startSoon;
            case LATEST -> Comparator.<Scored, Instant>comparing(s -> s.post().getCreatedAt()).reversed()
                    .thenComparing(Comparator.<Scored, Long>comparing(s -> s.post().getId()).reversed());
        };
    }

    private static BusinessException invalid(String field) {
        return new BusinessException(ErrorCode.INVALID_REQUEST, List.of(new Detail(field, "INVALID")));
    }

    private record Scored(Post post, RecommendationScore score) {
    }
}
