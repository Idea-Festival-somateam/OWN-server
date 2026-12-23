package com.example.own.grade.service;

import com.example.own.attendance.domain.Attendance;
import com.example.own.attendance.domain.AttendancePolicy;
import com.example.own.attendance.domain.AttendanceSheet;
import com.example.own.attendance.domain.AttendanceStatus;
import com.example.own.attendance.repository.AttendanceRepository;
import com.example.own.attendance.repository.AttendanceSheetRepository;
import com.example.own.grade.domain.AppliedGame;
import com.example.own.grade.domain.GameOutcome;
import com.example.own.grade.domain.OwnLevel;
import com.example.own.grade.repository.AppliedGameRepository;
import com.example.own.grade.repository.OwnLevelRepository;
import com.example.own.notification.service.NotificationMessage;
import com.example.own.notification.service.NotificationSender;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostStatus;
import com.example.own.post.repository.PostRepository;
import com.example.own.review.domain.GameReview;
import com.example.own.review.domain.LevelComparison;
import com.example.own.review.repository.GameReviewRepository;
import com.example.own.user.domain.Level;
import com.example.own.user.domain.Sport;
import com.example.own.user.repository.UserRepository;
import com.example.own.video.service.VideoGrades;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 평가 기한이 끝난 경기 하나를 OWN 등급에 반영한다 (PRD v2 BR-104, BR-105). 경기마다 따로 트랜잭션을 연다.
 * 모집글 행을 잠가서, 기한 직전에 들어온 평가 저장이 끝난 뒤에 읽고, 같은 경기를 두 번 반영하지 않는다.
 */
@Component
class OwnLevelApplier {

    private final PostRepository posts;
    private final AttendanceSheetRepository sheets;
    private final AttendanceRepository attendances;
    private final GameReviewRepository reviews;
    private final AppliedGameRepository appliedGames;
    private final OwnLevelRepository levels;
    private final UserRepository users;
    private final NotificationSender notifications;
    private final VideoGrades videoGrades;

    OwnLevelApplier(PostRepository posts, AttendanceSheetRepository sheets, AttendanceRepository attendances,
                    GameReviewRepository reviews, AppliedGameRepository appliedGames, OwnLevelRepository levels,
                    UserRepository users, NotificationSender notifications, VideoGrades videoGrades) {
        this.videoGrades = videoGrades;
        this.notifications = notifications;
        this.posts = posts;
        this.sheets = sheets;
        this.attendances = attendances;
        this.reviews = reviews;
        this.appliedGames = appliedGames;
        this.levels = levels;
        this.users = users;
    }

    /** @return 이번에 반영했으면 true. 대상이 아니거나 이미 반영했으면 false */
    @Transactional
    public boolean apply(long postId, Instant now) {
        // 잠금이 트랜잭션의 첫 조회여야 한다. 뒤의 조회가 잠근 시점의 값을 본다
        Post post = posts.findByIdForUpdate(postId).orElse(null);
        if (post == null || post.getClubId() == null || post.getStatus() == PostStatus.CANCELLED
                || post.getSport() == Sport.OTHER || appliedGames.existsById(postId)) {
            return false;
        }
        Instant openedAt = sheets.findByPostId(postId).map(AttendanceSheet::getRecordedAt).orElse(null);
        if (openedAt == null || now.isBefore(openedAt.plus(AttendancePolicy.REVIEW_PERIOD))) {
            return false;
        }
        Set<Long> attended = attendances.findByPostId(postId).stream()
                .filter(item -> item.getStatus() == AttendanceStatus.PRESENT
                        || item.getStatus() == AttendanceStatus.LATE)
                .map(Attendance::getUserId)
                .collect(Collectors.toSet());
        // 출석한 사람끼리 남긴 수준 비교만 센다 (BR-59)
        Map<Long, List<LevelComparison>> received = reviews.findByPostId(postId).stream()
                .filter(review -> attended.contains(review.getReviewerId()) && attended.contains(review.getTargetId())
                        && review.getLevelComparison() != null)
                .collect(Collectors.groupingBy(GameReview::getTargetId,
                        Collectors.mapping(GameReview::getLevelComparison, Collectors.toList())));
        received.forEach((userId, comparisons) -> apply(userId, post.getSport(), GameOutcome.of(
                count(comparisons, LevelComparison.HIGHER), count(comparisons, LevelComparison.SAME),
                count(comparisons, LevelComparison.LOWER))));
        appliedGames.save(new AppliedGame(postId, now));
        return true;
    }

    private void apply(long userId, Sport sport, GameOutcome outcome) {
        OwnLevel level = levels.findByUserIdAndSport(userId, sport).orElse(null);
        if (level == null) {
            // 영상 등급이 있으면 거기서, 없으면 본인 수준에서 시작한다 (BR-103)
            Level start = videoGrades.levelsOf(List.of(userId), sport).get(userId);
            if (start == null) {
                start = users.findById(userId)
                        .flatMap(user -> user.getSports().stream()
                                .filter(preference -> preference.getSport() == sport)
                                .map(preference -> preference.getLevel())
                                .filter(Objects::nonNull)
                                .findFirst())
                        .orElse(null);
            }
            // 평가를 받은 뒤 그 종목을 지웠고 영상 등급도 없으면 시작점이 없어서 반영하지 않는다
            if (start == null) {
                return;
            }
            level = levels.save(new OwnLevel(userId, sport, start));
        }
        Level before = level.getLevel();
        if (level.apply(outcome)) {
            // 반영한 경기는 다시 반영하지 않으므로(own_level_games) 알림도 한 번만 간다
            notifications.send(NotificationMessage.ownLevelChanged(userId, sport, before, level.getLevel()));
        }
    }

    private static long count(List<LevelComparison> comparisons, LevelComparison value) {
        return comparisons.stream().filter(value::equals).count();
    }
}
