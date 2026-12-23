package com.example.own.review.service;

import com.example.own.attendance.domain.AttendanceSheet;
import com.example.own.attendance.repository.AttendanceSheetRepository;
import com.example.own.notification.service.NotificationMessage;
import com.example.own.notification.service.NotificationSender;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostStatus;
import com.example.own.post.repository.PostRepository;
import com.example.own.review.repository.MvpVoteRepository;
import com.example.own.review.service.GameRecords.Game;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 평가 기한이 끝난 경기 하나의 MVP에게 알린다 (PRD v2 BR-108). 모집글 행을 잠가서 기한 직전의 투표가 끝난 뒤에 세고,
 * 처리한 시간을 남겨서 서버를 다시 켜도 두 번 가지 않는다.
 */
@Component
class MvpNotifier {

    private final PostRepository posts;
    private final AttendanceSheetRepository sheets;
    private final MvpVoteRepository votes;
    private final GameRecords games;
    private final NotificationSender notifications;

    MvpNotifier(PostRepository posts, AttendanceSheetRepository sheets, MvpVoteRepository votes, GameRecords games,
                NotificationSender notifications) {
        this.posts = posts;
        this.sheets = sheets;
        this.votes = votes;
        this.games = games;
        this.notifications = notifications;
    }

    /** @return 알린 사람의 수 */
    @Transactional
    public int notify(long postId, Instant now) {
        Post post = posts.findByIdForUpdate(postId).orElse(null);
        AttendanceSheet sheet = sheets.findByPostId(postId).orElse(null);
        if (post == null || post.getClubId() == null || post.getStatus() == PostStatus.CANCELLED || sheet == null) {
            return 0;
        }
        Game game = games.of(post);
        if (!game.finalized(now) || !sheet.markMvpNotified(now)) {
            return 0;
        }
        List<Long> mvps = game.mvps(votes.findByPostId(postId));
        mvps.forEach(userId -> notifications.send(
                NotificationMessage.mvpSelected(userId, post.getClubId(), postId, post.getTitle())));
        return mvps.size();
    }
}
