package com.example.own.review.service;

import com.example.own.block.service.BlockQuery;
import com.example.own.global.config.ClockConfig;
import com.example.own.grade.service.OwnLevels;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.moderation.service.Timeouts;
import com.example.own.post.domain.Post;
import com.example.own.post.repository.PostRepository;
import com.example.own.review.domain.GameReview;
import com.example.own.review.domain.MvpVote;
import com.example.own.review.dto.MvpVoteResponse;
import com.example.own.review.dto.ReviewRequest;
import com.example.own.review.dto.ReviewSheetResponse;
import com.example.own.review.dto.ReviewTargetResponse;
import com.example.own.review.repository.GameReviewRepository;
import com.example.own.review.repository.MvpVoteRepository;
import com.example.own.review.service.GameRecords.Game;
import com.example.own.user.domain.Level;
import com.example.own.user.domain.Sport;
import com.example.own.user.domain.User;
import com.example.own.user.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 활약 평가, 댓글, MVP 투표 (PRD v2 BR-58~64, BR-72, BR-73). 출석한 참가자만 한다.
 * 바꿀 때는 모집글 행을 먼저 잠근다. 같은 사람이 동시에 두 번 보내도 한 줄만 남는다.
 */
@Service
public class ReviewService {

    private final PostRepository posts;
    private final UserRepository users;
    private final GameReviewRepository reviews;
    private final MvpVoteRepository votes;
    private final GameRecords games;
    private final BlockQuery blocks;
    private final Clock clock;
    private final OwnLevels ownLevels;
    private final Timeouts timeouts;

    ReviewService(PostRepository posts, UserRepository users, GameReviewRepository reviews, MvpVoteRepository votes,
                  GameRecords games, BlockQuery blocks, Clock clock, OwnLevels ownLevels, Timeouts timeouts) {
        this.timeouts = timeouts;
        this.ownLevels = ownLevels;
        this.posts = posts;
        this.users = users;
        this.reviews = reviews;
        this.votes = votes;
        this.games = games;
        this.blocks = blocks;
        this.clock = clock;
    }

    /** 평가할 사람과 내가 남긴 평가. 기한이 지나도 볼 수 있다. */
    @Transactional(readOnly = true)
    public ReviewSheetResponse sheet(long postId, long userId) {
        Game game = games.of(posts.findById(postId).orElseThrow(ReviewService::postNotFound));
        requireOpenedAndAttended(game, userId);
        Set<Long> blocked = blocks.relatedUserIds(userId);
        List<Long> targetIds = game.statuses().keySet().stream()
                .filter(id -> id != userId && !blocked.contains(id) && game.statuses().get(id) != null)
                .toList();
        Map<Long, User> byId = users.findAllById(targetIds).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
        Map<Long, GameReview> mine = reviews.findByPostId(postId).stream()
                .filter(review -> review.getReviewerId() == userId)
                .collect(Collectors.toMap(GameReview::getTargetId, Function.identity()));
        Long votedFor = votes.findByPostIdAndVoterId(postId, userId)
                .map(MvpVote::getTargetId)
                .filter(targetIds::contains)
                .filter(game::attended)
                .orElse(null);
        Map<Long, Level> graded = ownLevels.gradedOf(targetIds, game.post().getSport());
        List<ReviewTargetResponse> targets = targetIds.stream()
                .filter(byId::containsKey)
                .map(id -> target(game, byId.get(id), mine.get(id), ownLevel(game.post(), byId.get(id), graded.get(id))))
                .toList();
        return new ReviewSheetResponse(postId, game.post().getSport(), game.post().getSportOther(),
                ClockConfig.toSeoul(game.openedAt()), ClockConfig.toSeoul(game.deadline()),
                !game.finalized(clock.instant()), votedFor, targets);
    }

    /**
     * 저장할 수 있는 요청인지 먼저 보고, 댓글을 AI가 검사해야 하는지 알려 준다 (BR-74).
     * 저장된 댓글과 같거나 댓글이 없으면 검사하지 않는다. 저장할 수 없는 요청의 댓글은 AI에 보내지 않게 여기서 거절한다.
     */
    @Transactional(readOnly = true)
    public boolean needsInspection(long postId, long userId, long targetId, ReviewRequest request) {
        Game game = requireOpen(games.of(posts.findById(postId).orElseThrow(ReviewService::postNotFound)), userId);
        checkWritable(game, requireTarget(game, userId, targetId), request);
        return checkComment(game, userId, request, storedOrNew(postId, userId, targetId));
    }

    /**
     * 한 사람에 대한 평가를 덮어쓴다. 모두 비우면 지운다. 불참한 사람은 댓글만 바꾼다.
     * 새 댓글은 검사를 거쳐야 하므로 {@link ReviewWriteService}로만 부른다.
     */
    @Transactional
    public ReviewTargetResponse write(long postId, long userId, long targetId, ReviewRequest request) {
        Game game = lockOpenGame(postId, userId);
        User target = requireTarget(game, userId, targetId);
        checkWritable(game, target, request);
        GameReview review = storedOrNew(postId, userId, targetId);
        checkComment(game, userId, request, review);
        if (game.attended(targetId)) {
            review.write(request.levelComparison(), request.performance(), request.comment());
        } else {
            // 그 전에 남긴 점수는 숨겨 둔다. 다시 출석으로 고치면 돌아와야 한다 (BR-59)
            review.write(review.getLevelComparison(), review.getPerformance(), request.comment());
        }
        if (!review.isEmpty()) {
            reviews.save(review);
            return target(game, target, review, currentOwnLevel(game.post(), target));
        }
        // 저장한 적이 없으면 아무 일도 없다
        reviews.delete(review);
        return target(game, target, null, currentOwnLevel(game.post(), target));
    }

    /** 내가 쓴 댓글만 지운다. 기한이 지나도 되고, 없어도 성공이다 (BR-73). */
    @Transactional
    public void deleteComment(long postId, long userId, long targetId) {
        posts.findByIdForUpdate(postId).orElseThrow(ReviewService::postNotFound);
        reviews.findByPostIdAndReviewerIdAndTargetId(postId, userId, targetId).ifPresent(review -> {
            review.deleteComment();
            if (review.isEmpty()) {
                reviews.delete(review);
            }
        });
    }

    /** @param targetId null이면 투표를 취소한다 */
    @Transactional
    public MvpVoteResponse vote(long postId, long userId, Long targetId) {
        Game game = lockOpenGame(postId, userId);
        if (targetId == null) {
            votes.findByPostIdAndVoterId(postId, userId).ifPresent(votes::delete);
            return new MvpVoteResponse(null);
        }
        requireTarget(game, userId, targetId);
        if (!game.attended(targetId)) {
            throw new BusinessException(ErrorCode.REVIEW_TARGET_ABSENT);
        }
        votes.findByPostIdAndVoterId(postId, userId).ifPresentOrElse(
                vote -> vote.changeTarget(targetId),
                () -> votes.save(new MvpVote(postId, userId, targetId)));
        return new MvpVoteResponse(targetId);
    }

    // 잠금이 트랜잭션의 첫 조회여야 한다. 앞에 다른 조회를 넣으면 MySQL에서 잠그기 전의 값을 보게 된다
    private Game lockOpenGame(long postId, long userId) {
        return requireOpen(games.of(posts.findByIdForUpdate(postId).orElseThrow(ReviewService::postNotFound)), userId);
    }

    private Game requireOpen(Game game, long userId) {
        requireOpenedAndAttended(game, userId);
        if (game.finalized(clock.instant())) {
            throw new BusinessException(ErrorCode.REVIEW_DEADLINE_PASSED);
        }
        return game;
    }

    private void checkWritable(Game game, User target, ReviewRequest request) {
        boolean scored = request.levelComparison() != null || request.performance() != null;
        if (scored && !game.attended(target.getId())) {
            throw new BusinessException(ErrorCode.REVIEW_TARGET_ABSENT);
        }
        if (request.levelComparison() != null && currentOwnLevel(game.post(), target) == null) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
    }

    private GameReview storedOrNew(long postId, long userId, long targetId) {
        return reviews.findByPostIdAndReviewerIdAndTargetId(postId, userId, targetId)
                .orElseGet(() -> new GameReview(postId, userId, targetId));
    }

    /**
     * 새로 쓰거나 고친 댓글이면 타임아웃이 아닌지 본다. 저장된 댓글을 그대로 보내면 점수만 고치는 것이라 타임아웃 중에도 된다 (BR-80).
     *
     * @return 새로 쓰거나 고친 댓글이면 true
     */
    private boolean checkComment(Game game, long userId, ReviewRequest request, GameReview stored) {
        if (request.comment() == null || request.comment().equals(stored.getComment())) {
            return false;
        }
        timeouts.requireNotBlocked(userId, game.post().getClubId());
        return true;
    }

    private static void requireOpenedAndAttended(Game game, long userId) {
        if (game.openedAt() == null) {
            throw new BusinessException(ErrorCode.REVIEW_NOT_OPEN);
        }
        if (!game.attended(userId)) {
            throw new BusinessException(ErrorCode.NOT_ATTENDED);
        }
    }

    /** 자기 자신이 아니고, 출석 기록이 있는 경기 참가자이고, 차단 관계가 아니어야 한다. */
    private User requireTarget(Game game, long userId, long targetId) {
        if (userId == targetId) {
            throw new BusinessException(ErrorCode.CANNOT_REVIEW_SELF);
        }
        if (game.statuses().get(targetId) == null) {
            throw new BusinessException(ErrorCode.REVIEW_TARGET_NOT_FOUND);
        }
        if (blocks.isBlockedBetween(userId, targetId)) {
            throw new BusinessException(ErrorCode.BLOCKED_USER);
        }
        return users.findById(targetId)
                .orElseThrow(() -> new BusinessException(ErrorCode.REVIEW_TARGET_NOT_FOUND));
    }

    /** 불참한 사람에게는 댓글만 보여 준다. 그 전에 남긴 점수는 결과에서도 빠진다 (BR-59, BR-64). */
    private static ReviewTargetResponse target(Game game, User user, GameReview review, Level ownLevel) {
        boolean attended = game.attended(user.getId());
        ReviewTargetResponse.Mine mine = null;
        if (review != null && (attended || review.getComment() != null)) {
            mine = new ReviewTargetResponse.Mine(attended ? review.getLevelComparison() : null,
                    attended ? review.getPerformance() : null, review.getComment());
        }
        return new ReviewTargetResponse(user.getId(), user.getNickname(), user.getProfileImageUrl(),
                game.statuses().get(user.getId()), ownLevel, mine);
    }

    private Level currentOwnLevel(Post post, User user) {
        return ownLevel(post, user,
                ownLevels.gradedOf(List.of(user.getId()), post.getSport()).get(user.getId()));
    }

    /**
     * 그 종목의 OWN 등급 (BR-103). 기타 종목이거나 본인 수준도 영상 등급도 없으면 null이다.
     *
     * @param graded 경기 결과가 반영된 등급이나 영상 등급. 없으면 null
     */
    private static Level ownLevel(Post post, User user, Level graded) {
        if (post.getSport() == Sport.OTHER) {
            return null;
        }
        if (graded != null) {
            return graded;
        }
        return user.getSports().stream()
                .filter(preference -> preference.getSport() == post.getSport())
                .map(preference -> preference.getLevel())
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(null);
    }

    private static BusinessException postNotFound() {
        return new BusinessException(ErrorCode.POST_NOT_FOUND);
    }
}
