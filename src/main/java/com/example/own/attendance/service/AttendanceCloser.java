package com.example.own.attendance.service;

import com.example.own.attendance.domain.Attendance;
import com.example.own.attendance.domain.AttendancePolicy;
import com.example.own.attendance.domain.AttendanceSheet;
import com.example.own.attendance.domain.AttendanceStatus;
import com.example.own.attendance.repository.AttendanceRepository;
import com.example.own.attendance.repository.AttendanceSheetRepository;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostStatus;
import com.example.own.post.repository.PostRepository;
import java.time.Instant;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 모임 하나를 전원 출석으로 처리한다 (PRD v2 BR-56). 모임마다 따로 트랜잭션을 열어서 하나가 실패해도 나머지는 처리된다.
 * 직접 기록과 겹치지 않게 모집글 행을 잠그고 다시 확인한다.
 */
@Component
class AttendanceCloser {

    private final PostRepository posts;
    private final AttendanceSheetRepository sheets;
    private final AttendanceRepository attendances;
    private final GameParticipants gameParticipants;
    private final AttendanceNotifier notifier;

    AttendanceCloser(PostRepository posts, AttendanceSheetRepository sheets, AttendanceRepository attendances,
                     GameParticipants gameParticipants, AttendanceNotifier notifier) {
        this.notifier = notifier;
        this.posts = posts;
        this.sheets = sheets;
        this.attendances = attendances;
        this.gameParticipants = gameParticipants;
    }

    /** @return 전원 출석으로 처리했으면 true. 그 사이에 기록됐거나 대상이 아니면 false */
    @Transactional
    public boolean close(long postId, Instant now) {
        Post post = posts.findByIdForUpdate(postId).orElse(null);
        if (post == null || post.getClubId() == null || post.getStatus() == PostStatus.CANCELLED) {
            return false;
        }
        Instant deadline = AttendancePolicy.recordDeadline(post.getEndAt());
        if (now.isBefore(deadline)) {
            return false;
        }
        AttendanceSheet sheet = sheets.findByPostId(postId).orElse(null);
        if (sheet != null && sheet.isRecorded()) {
            return false;
        }
        if (sheet == null) {
            sheet = sheets.save(new AttendanceSheet(postId));
        }
        sheet.recordAutomatically(deadline);
        Set<Long> attendedIds = gameParticipants.of(post).userIds();
        attendances.saveAll(attendedIds.stream()
                .map(userId -> new Attendance(postId, userId, AttendanceStatus.PRESENT))
                .toList());
        notifier.reviewOpened(post, sheet, attendedIds, now);
        return true;
    }
}
