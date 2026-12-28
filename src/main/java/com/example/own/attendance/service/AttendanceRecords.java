package com.example.own.attendance.service;

import com.example.own.attendance.domain.AttendancePolicy;
import com.example.own.attendance.domain.AttendanceSheet;
import com.example.own.attendance.repository.AttendanceRepository;
import com.example.own.attendance.repository.AttendanceSheetRepository;
import com.example.own.attendance.repository.HostAbsentReportRepository;
import com.example.own.club.service.ClubPostAccess;
import com.example.own.post.domain.Post;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Component;

/** 클럽과 모집글 쪽에서 출석 기록을 볼 때 쓰는 창구. 클럽과 모집글의 서비스에 기대지 않아서 서로 부르는 고리가 생기지 않는다. */
@Component
public class AttendanceRecords {

    private final AttendanceSheetRepository sheets;
    private final AttendanceRepository attendances;
    private final HostAbsentReportRepository reports;
    private final GameParticipants gameParticipants;
    private final ClubPostAccess clubs;
    private final AttendanceNotifier notifier;

    AttendanceRecords(AttendanceSheetRepository sheets, GameParticipants gameParticipants, ClubPostAccess clubs,
                      AttendanceNotifier notifier, AttendanceRepository attendances,
                      HostAbsentReportRepository reports) {
        this.attendances = attendances;
        this.reports = reports;
        this.sheets = sheets;
        this.gameParticipants = gameParticipants;
        this.clubs = clubs;
        this.notifier = notifier;
    }

    /** 끝난 모임 중 출석 기록 기한이나 평가 기한이 남은 것이 있는가 (PRD v2 BR-47) */
    public boolean existOpenOfClub(long clubId, Instant now) {
        Instant recordedAfter = now.minus(AttendancePolicy.REVIEW_PERIOD);
        return sheets.existsOpenOfClub(clubId, now, recordedAfter, recordedAfter.minus(AttendancePolicy.RECORD_PERIOD));
    }

    /**
     * 클럽장이 그 모임에 참가했다. 이제 클럽장이 기록하므로 대리인은 없어지고, 그 사람에게 알린다 (BR-54, BR-108).
     * READ COMMITTED 트랜잭션에서 모집글 행을 잠근 뒤에 부른다.
     */
    public void leaderJoined(Post post) {
        AttendanceSheet sheet = sheets.findByPostId(post.getId()).orElse(null);
        if (sheet == null || sheet.getDeputyUserId() == null) {
            return;
        }
        Long deputyId = sheet.getDeputyUserId();
        // 참가를 취소하거나 클럽을 떠나서 이미 대리인이 아닌 사람에게는 알리지 않는다
        boolean active = sheet.deputyMatches(clubs.memberIdsOf(post.getClubId(), List.of(deputyId)).get(deputyId),
                gameParticipants.of(post).participationIds().get(deputyId));
        sheet.clearDeputy();
        if (active) {
            notifier.deputyChanged(post, deputyId, false);
        }
    }

    /** 모집글이 삭제됐다. 시작 전에만 지울 수 있어서 남은 것은 대리인과 방장이 미리 띄운 QR뿐이다. */
    public void postDeleted(long postId) {
        attendances.deleteByPostId(postId);
        reports.deleteByPostId(postId);
        sheets.deleteByPostId(postId);
    }

    /** 일정이나 장소가 바뀌었다. 미리 띄운 QR과 그걸로 찍은 출석은 버린다. 모집글 행을 잠근 뒤에 부른다. */
    public void rescheduled(long postId) {
        attendances.deleteByPostId(postId);
        reports.deleteByPostId(postId);
        sheets.findByPostId(postId).ifPresent(AttendanceSheet::resetQr);
    }
}
