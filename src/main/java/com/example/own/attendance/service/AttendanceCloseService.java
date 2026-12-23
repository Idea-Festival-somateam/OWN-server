package com.example.own.attendance.service;

import com.example.own.attendance.domain.AttendancePolicy;
import com.example.own.attendance.repository.AttendanceSheetRepository;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

/** 모임이 끝나고 48시간 동안 기록하지 않은 출석을 전원 출석으로 처리한다 (PRD v2 BR-56). */
@Service
public class AttendanceCloseService {

    private static final Logger log = LoggerFactory.getLogger(AttendanceCloseService.class);

    /** 한 번에 처리하는 최대 개수. 넘치면 다음 주기에 이어서 처리한다. */
    static final int BATCH_SIZE = 500;

    private final AttendanceSheetRepository sheets;
    private final AttendanceCloser closer;

    AttendanceCloseService(AttendanceSheetRepository sheets, AttendanceCloser closer) {
        this.sheets = sheets;
        this.closer = closer;
    }

    /**
     * @param now 서버 시간 (Clock 빈에서 구해 넘긴다)
     * @return 전원 출석으로 처리한 모임의 수
     */
    public int process(Instant now) {
        int closed = 0;
        for (long postId : sheets.findUnrecordedPostIds(now.minus(AttendancePolicy.RECORD_PERIOD),
                PageRequest.of(0, BATCH_SIZE))) {
            try {
                if (closer.close(postId, now)) {
                    closed++;
                }
            } catch (RuntimeException e) {
                // 한 모임의 실패가 나머지를 막지 않는다. 다음 주기에 다시 시도한다
                log.error("자동 출석 처리 실패 postId={}", postId, e);
            }
        }
        return closed;
    }
}
