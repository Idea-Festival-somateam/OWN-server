package com.example.own.promotion.service;

import com.example.own.attendance.service.AttendanceRates;
import com.example.own.block.service.BlockQuery;
import com.example.own.club.service.ClubPostAccess;
import com.example.own.club.service.ClubPromotionTargets;
import com.example.own.follow.service.FollowQuery;
import com.example.own.grade.service.OwnLevels;
import com.example.own.notification.service.PromotionInbox;
import com.example.own.participation.domain.Participation;
import com.example.own.participation.domain.ParticipationStatus;
import com.example.own.participation.repository.ParticipationRepository;
import com.example.own.participation.service.SportLevels;
import com.example.own.post.domain.JoinApplicant;
import com.example.own.post.domain.JoinCheck;
import com.example.own.post.domain.Post;
import com.example.own.promotion.domain.PromotionAudience;
import com.example.own.promotion.repository.PromotionCandidateRepository;
import com.example.own.recommendation.domain.RecommendationScore;
import com.example.own.user.domain.Level;
import com.example.own.user.domain.PreferredTime;
import com.example.own.user.domain.Sport;
import com.example.own.user.repository.UserRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * 홍보 받을 사람과 클럽을 규칙으로 고른다 (PRD v2 BR-88, BR-89, BR-91). AI는 고르지 않는다.
 * 점수와 참가 조건은 조건 추천, 참가 신청과 같은 코드({@link RecommendationScore}, {@link JoinCheck})로 본다.
 */
@Component
class PromotionTargets {

    static final int MAX_USERS = 30;
    static final int MAX_CLUBS = 10;
    /** 한 번에 읽는 회원 수와 클럽 수 */
    private static final int CHUNK_SIZE = 1000;
    private static final int CLUB_CHUNK_SIZE = 50;

    private static final Comparator<Candidate> RANKING = Comparator.comparingInt(Candidate::score).reversed()
            // 출석률이 아직 없는 사람은 같은 점수의 맨 뒤다
            .thenComparing(Candidate::attendanceRate, Comparator.nullsLast(Comparator.reverseOrder()))
            .thenComparing(Candidate::userId);

    private final PromotionCandidateRepository candidates;
    private final UserRepository users;
    private final ParticipationRepository participations;
    private final SportLevels sportLevels;
    private final OwnLevels ownLevels;
    private final AttendanceRates attendanceRates;
    private final BlockQuery blocks;
    private final FollowQuery follows;
    private final ClubPostAccess clubs;
    private final ClubPromotionTargets clubTargets;
    private final PromotionInbox inbox;

    PromotionTargets(PromotionCandidateRepository candidates, UserRepository users,
                     ParticipationRepository participations, SportLevels sportLevels, OwnLevels ownLevels,
                     AttendanceRates attendanceRates, BlockQuery blocks, FollowQuery follows, ClubPostAccess clubs,
                     ClubPromotionTargets clubTargets, PromotionInbox inbox) {
        this.candidates = candidates;
        this.users = users;
        this.participations = participations;
        this.sportLevels = sportLevels;
        this.ownLevels = ownLevels;
        this.attendanceRates = attendanceRates;
        this.blocks = blocks;
        this.follows = follows;
        this.clubs = clubs;
        this.clubTargets = clubTargets;
        this.inbox = inbox;
    }

    private record Candidate(long userId, int score, Integer attendanceRate) {
    }

    /** 대상마다 그것만 골랐을 때 지금 받을 수 */
    Map<PromotionAudience, Integer> expectedCounts(Post post, long senderId, Set<PromotionAudience> audiences,
                                                   Instant now) {
        Map<PromotionAudience, Set<Long>> members = new EnumMap<>(PromotionAudience.class);
        Map<PromotionAudience, Integer> counts = new EnumMap<>(PromotionAudience.class);
        for (PromotionAudience audience : audiences) {
            if (audience == PromotionAudience.SIMILAR_CLUBS) {
                counts.put(audience, clubStaff(post, senderId).size());
            } else {
                members.put(audience, usersIn(audience, post, senderId));
            }
        }
        List<Long> ranked = rank(post, senderId, union(members.values()), now);
        members.forEach((audience, ids) ->
                counts.put(audience, (int) ranked.stream().filter(ids::contains).limit(MAX_USERS).count()));
        return counts;
    }

    /**
     * 받을 개인을 순위대로 30명까지 고르고 그 회원 행을 잠근다. 여러 홍보가 동시에 같은 사람을 골라도
     * 잠근 뒤 오늘 받은 수를 다시 세서 하루 3개를 넘지 않는다. 그 사이에 3개를 채운 사람은 빼고 다음 순위로 채운다.
     */
    List<Long> lockUsers(Post post, long senderId, Set<PromotionAudience> audiences, Instant now) {
        List<Long> ranked = rank(post, senderId, union(audiences.stream()
                .filter(audience -> audience != PromotionAudience.SIMILAR_CLUBS)
                .map(audience -> usersIn(audience, post, senderId)).toList()), now);
        List<Long> chosen = new ArrayList<>();
        int next = 0;
        while (chosen.size() < MAX_USERS && next < ranked.size()) {
            int end = Math.min(next + MAX_USERS - chosen.size(), ranked.size());
            List<Long> batch = ranked.subList(next, end);
            users.lockAll(batch);
            Set<Long> closed = inbox.closedToPromotedPost(batch, now);
            batch.stream().filter(userId -> !closed.contains(userId)).forEach(chosen::add);
            next = end;
        }
        return chosen;
    }

    /**
     * 홍보할 클럽을 순서대로 10개까지. 작성자나 보내는 사람과 차단 관계이거나 클럽 홍보 알림을 끈 사람은 뺀다.
     *
     * @return 클럽마다 받을 클럽장과 운영진. 받을 사람이 없는 클럽은 빼고 다음 클럽으로 채운다
     */
    Map<Long, List<Long>> clubStaff(Post post, long senderId) {
        List<Long> ordered = clubTargets.similarClubIds(post.getClubId(), post.getSport(), post.getRegion());
        Set<Long> blocked = blockedWith(post, senderId);
        Map<Long, List<Long>> chosen = new LinkedHashMap<>();
        for (int from = 0; from < ordered.size() && chosen.size() < MAX_CLUBS; from += CLUB_CHUNK_SIZE) {
            List<Long> chunk = ordered.subList(from, Math.min(from + CLUB_CHUNK_SIZE, ordered.size()));
            Map<Long, List<Long>> staff = clubTargets.staffOf(chunk);
            Set<Long> off = inbox.closedToClubPromotion(union(staff.values()));
            for (Long clubId : chunk) {
                List<Long> receivers = staff.getOrDefault(clubId, List.of()).stream()
                        .filter(userId -> !blocked.contains(userId) && !off.contains(userId)).toList();
                if (!receivers.isEmpty() && chosen.size() < MAX_CLUBS) {
                    chosen.put(clubId, receivers);
                }
            }
        }
        return chosen;
    }

    private Set<Long> usersIn(PromotionAudience audience, Post post, long senderId) {
        return switch (audience) {
            case MATCHING_USERS -> candidates.findMatchingIds(post.getRegion(), post.getSport());
            case CLUB_MEMBERS -> clubs.memberUserIds(post.getClubId());
            case FOLLOWERS -> follows.followerIds(senderId);
            case SIMILAR_CLUBS -> throw new IllegalArgumentException("개인 대상이 아니다: " + audience);
        };
    }

    /** 받을 수 있는 사람만 순위대로 */
    private List<Long> rank(Post post, long senderId, Set<Long> userIds, Instant now) {
        Set<Long> pool = new HashSet<>(userIds);
        pool.remove(senderId);
        pool.remove(post.getAuthorId());
        participations.findByPostIdAndStatusOrderByIdAsc(post.getId(), ParticipationStatus.CONFIRMED).stream()
                .map(Participation::getUserId).forEach(pool::remove);
        pool.removeAll(blockedWith(post, senderId));
        Set<Long> kicked = post.getClubId() == null ? Set.of() : clubs.kickedUserIds(post.getClubId());

        List<Long> all = List.copyOf(pool);
        List<Candidate> ranked = new ArrayList<>();
        for (int from = 0; from < all.size(); from += CHUNK_SIZE) {
            ranked.addAll(score(post, all.subList(from, Math.min(from + CHUNK_SIZE, all.size())), kicked, now));
        }
        return ranked.stream().sorted(RANKING).map(Candidate::userId).toList();
    }

    private List<Candidate> score(Post post, List<Long> userIds, Set<Long> kicked, Instant now) {
        Set<Long> closed = inbox.closedToPromotedPost(userIds, now);
        Map<Long, Level> levels = sportLevels.levelsOf(userIds, post.getSport(), post.getSportOther());
        Map<Long, Level> applied = post.getSport() == Sport.OTHER ? Map.of()
                : ownLevels.appliedOf(userIds, post.getSport());
        var rates = attendanceRates.of(userIds);
        Map<Long, List<PreferredTime>> times = candidates.findPreferredTimes(userIds).stream()
                .collect(Collectors.groupingBy(PromotionCandidateRepository.Time::userId,
                        Collectors.mapping(PromotionCandidateRepository.Time::preferredTime, Collectors.toList())));
        Set<Long> thisClub = post.getClubId() == null ? Set.of() : Set.of(post.getClubId());

        List<Candidate> result = new ArrayList<>();
        for (PromotionCandidateRepository.Person person : candidates.findPeople(userIds)) {
            long userId = person.userId();
            if (closed.contains(userId)) {
                continue;
            }
            Level level = levels.get(userId);
            Integer rate = rates.containsKey(userId) ? rates.get(userId).rate() : null;
            // 차단 관계는 이미 뺐다. '멤버만' 글의 대상은 그 클럽 멤버뿐이라 이 클럽의 멤버로 본다
            JoinApplicant applicant = new JoinApplicant(userId, person.gender(), person.birthDate(), level,
                    applied.getOrDefault(userId, post.getSport() == Sport.OTHER ? null : level), rate, false,
                    thisClub, kicked.contains(userId) ? thisClub : Set.of());
            if (JoinCheck.blockedBy(post, applicant, now).isEmpty()) {
                result.add(new Candidate(userId, RecommendationScore.of(post,
                        applicant.levelFor(post.getConditions().levelBasis()),
                        times.getOrDefault(userId, List.of())).score(), rate));
            }
        }
        return result;
    }

    private Set<Long> blockedWith(Post post, long senderId) {
        Set<Long> blocked = new HashSet<>(blocks.relatedUserIds(post.getAuthorId()));
        blocked.addAll(blocks.relatedUserIds(senderId));
        return blocked;
    }

    private static Set<Long> union(Collection<? extends Collection<Long>> groups) {
        return groups.stream().flatMap(Collection::stream).collect(Collectors.toSet());
    }
}
