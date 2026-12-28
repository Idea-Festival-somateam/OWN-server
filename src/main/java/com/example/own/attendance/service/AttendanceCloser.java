package com.example.own.attendance.service;

import com.example.own.attendance.domain.Attendance;
import com.example.own.attendance.domain.AttendanceSheet;
import com.example.own.attendance.domain.AttendanceStatus;
import com.example.own.attendance.repository.AttendanceRepository;
import com.example.own.attendance.repository.AttendanceSheetRepository;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostStatus;
import com.example.own.post.repository.PostRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 끝난 모임 하나의 QR 출석을 마감한다. 찍지 않은 참가자는 노쇼가 되고, 48시간 안에 고칠 수 있다.
 * 모임마다 따로 트랜잭션을 열어서 하나가 실패해도 나머지는 처리된다. 직접 수정과 겹치지 않게 모집글 행을 잠그고 다시 확인한다.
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

    /** @return 마감했으면 true. 그 사이에 기록됐거나 대상이 아니면 false */
    @Transactional
    public boolean close(long postId, Instant now) {
        Post post = posts.findByIdForUpdate(postId).orElse(null);
        if (post == null || post.getStatus() == PostStatus.CANCELLED || now.isBefore(post.getEndAt())) {
            return false;
        }
        AttendanceSheet sheet = sheets.findByPostId(postId).orElse(null);
        if (sheet == null || !sheet.isQrOpened() || sheet.isRecorded()) {
            return false;
        }
        Map<Long, AttendanceStatus> statuses = new LinkedHashMap<>(attendances.findByPostId(postId).stream()
                .collect(Collectors.toMap(Attendance::getUserId, Attendance::getStatus)));
        List<Long> noShows = new ArrayList<>(gameParticipants.of(post).userIds());
        noShows.removeAll(statuses.keySet());
        attendances.saveAll(noShows.stream()
                .map(userId -> new Attendance(postId, userId, AttendanceStatus.NO_SHOW))
                .toList());
        sheet.recordAutomatically(post.getEndAt());
        notifier.noShow(post, noShows);
        notifier.reviewOpened(post, sheet, statuses.keySet().stream()
                .filter(userId -> statuses.get(userId) != AttendanceStatus.NO_SHOW)
                .toList(), now);
        return true;
    }
}
