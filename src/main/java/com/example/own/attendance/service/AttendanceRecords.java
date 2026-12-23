package com.example.own.attendance.service;

import com.example.own.attendance.domain.AttendancePolicy;
import com.example.own.attendance.repository.AttendanceSheetRepository;
import java.time.Instant;
import org.springframework.stereotype.Component;

/** 클럽과 모집글 쪽에서 출석 기록을 볼 때 쓰는 창구. 다른 서비스에 기대지 않아서 서로 부르는 고리가 생기지 않는다. */
@Component
public class AttendanceRecords {

    private final AttendanceSheetRepository sheets;

    AttendanceRecords(AttendanceSheetRepository sheets) {
        this.sheets = sheets;
    }

    /** 끝난 모임 중 출석 기록 기한이나 평가 기한이 남은 것이 있는가 (PRD v2 BR-47) */
    public boolean existOpenOfClub(long clubId, Instant now) {
        Instant recordedAfter = now.minus(AttendancePolicy.REVIEW_PERIOD);
        return sheets.existsOpenOfClub(clubId, now, recordedAfter, recordedAfter.minus(AttendancePolicy.RECORD_PERIOD));
    }

    /** 클럽장이 그 모임에 참가했다. 이제 클럽장이 기록하므로 대리인은 없어진다 (BR-54). 모집글 행을 잠근 뒤에 부른다. */
    public void leaderJoined(long postId) {
        sheets.clearDeputy(postId);
    }

    /** 모집글이 삭제됐다. 시작 전에만 지울 수 있어서 남은 것은 대리인뿐이다. */
    public void postDeleted(long postId) {
        sheets.deleteByPostId(postId);
    }
}
