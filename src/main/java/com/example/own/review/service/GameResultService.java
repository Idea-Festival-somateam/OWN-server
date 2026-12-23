package com.example.own.review.service;

import com.example.own.club.service.ClubPostAccess;
import com.example.own.global.config.ClockConfig;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.post.repository.PostRepository;
import com.example.own.review.domain.GameReview;
import com.example.own.review.domain.MvpVote;
import com.example.own.review.dto.GameResultResponse;
import com.example.own.review.repository.GameReviewRepository;
import com.example.own.review.repository.MvpVoteRepository;
import com.example.own.review.service.GameRecords.Game;
import com.example.own.user.domain.User;
import com.example.own.user.repository.UserRepository;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 경기 결과 (PRD v2 BR-60~62, BR-70, BR-72). 평가 기한이 끝난 뒤에 한꺼번에 보여 준다.
 * 쓴 사람은 어디에도 넣지 않고, 댓글은 글자 순으로 줘서 쓴 순서를 알 수 없게 한다.
 */
@Service
public class GameResultService {

    private final PostRepository posts;
    private final UserRepository users;
    private final GameReviewRepository reviews;
    private final MvpVoteRepository votes;
    private final GameRecords games;
    private final ClubPostAccess clubs;
    private final Clock clock;

    GameResultService(PostRepository posts, UserRepository users, GameReviewRepository reviews,
                      MvpVoteRepository votes, GameRecords games, ClubPostAccess clubs, Clock clock) {
        this.posts = posts;
        this.users = users;
        this.reviews = reviews;
        this.votes = votes;
        this.games = games;
        this.clubs = clubs;
        this.clock = clock;
    }

    /** 경기 참가자와 클럽 멤버만 본다. 댓글은 클럽 멤버에게는 모두, 그 밖의 참가자에게는 자기 것만 준다. */
    @Transactional(readOnly = true)
    public GameResultResponse get(long postId, long userId) {
        Game game = games.of(posts.findById(postId)
                .orElseThrow(() -> new BusinessException(ErrorCode.POST_NOT_FOUND)));
        boolean member = clubs.roleOf(game.post().getClubId(), userId).isPresent();
        if (!member && !game.statuses().containsKey(userId)) {
            throw new BusinessException(ErrorCode.NOT_CLUB_MEMBER);
        }
        if (!game.finalized(clock.instant())) {
            // 출석을 아직 기록하지 않았으면 기한도 없다
            return new GameResultResponse(postId, false,
                    game.deadline() == null ? null : ClockConfig.toSeoul(game.deadline()), List.of(), List.of());
        }

        Map<Long, User> byId = users.findAllById(game.statuses().keySet()).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
        // 불참한 사람이 쓴 것은 뺀다. 받은 댓글은 남는다 (BR-59, BR-64)
        Map<Long, List<GameReview>> received = reviews.findByPostId(postId).stream()
                .filter(review -> game.attended(review.getReviewerId()))
                .collect(Collectors.groupingBy(GameReview::getTargetId));
        Map<Long, Long> tally = votes.findByPostId(postId).stream()
                .filter(vote -> game.attended(vote.getVoterId()) && game.attended(vote.getTargetId()))
                .collect(Collectors.groupingBy(MvpVote::getTargetId, Collectors.counting()));
        long top = tally.values().stream().mapToLong(Long::longValue).max().orElse(0);

        List<GameResultResponse.Person> mvps = game.statuses().keySet().stream()
                .filter(id -> byId.containsKey(id) && top > 0 && tally.getOrDefault(id, 0L) == top)
                .map(id -> new GameResultResponse.Person(id, byId.get(id).getNickname(),
                        byId.get(id).getProfileImageUrl()))
                .toList();
        List<GameResultResponse.Participant> participants = game.statuses().keySet().stream()
                .filter(byId::containsKey)
                .map(id -> participant(game, byId.get(id), received.getOrDefault(id, List.of()),
                        member || id == userId))
                .toList();
        return new GameResultResponse(postId, true, ClockConfig.toSeoul(game.deadline()), mvps, participants);
    }

    private static GameResultResponse.Participant participant(Game game, User user, List<GameReview> received,
                                                              boolean showComments) {
        List<GameReview> scored = game.attended(user.getId()) ? received : List.of();
        List<String> comments = showComments
                ? received.stream().map(GameReview::getComment).filter(Objects::nonNull).sorted().toList()
                : null;
        return new GameResultResponse.Participant(user.getId(), user.getNickname(), user.getProfileImageUrl(),
                game.statuses().get(user.getId()),
                Scores.average(scored.stream().map(GameReview::getPerformance).toList()),
                Scores.counts(scored.stream().map(GameReview::getLevelComparison).toList()),
                comments);
    }
}
