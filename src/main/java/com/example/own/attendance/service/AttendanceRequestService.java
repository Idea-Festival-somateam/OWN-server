package com.example.own.attendance.service;

import com.example.own.attendance.domain.AttendancePolicy;
import com.example.own.attendance.repository.AttendanceSheetRepository;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

/** 모임이 끝났을 때와, 기한 12시간 전까지 기록이 없을 때 출석 기록을 요청한다 (PRD v2 BR-108). */
@Service
public class AttendanceRequestService {

    private static final Logger log = LoggerFactory.getLogger(AttendanceRequestService.class);

    /** 한 번에 처리하는 최대 개수. 넘치면 다음 주기에 이어서 처리한다. */
    static final int BATCH_SIZE = 500;

    private final AttendanceSheetRepository sheets;
    private final AttendanceRequester requester;

    AttendanceRequestService(AttendanceSheetRepository sheets, AttendanceRequester requester) {
        this.sheets = sheets;
        this.requester = requester;
    }

    /**
     * @param now 서버 시간 (Clock 빈에서 구해 넘긴다)
     * @return 요청을 보낸 모임의 수
     */
    public int process(Instant now) {
        Instant endedAfter = now.minus(AttendancePolicy.RECORD_PERIOD);
        int requested = 0;
        for (long postId : sheets.findPostIdsToRequest(now, endedAfter,
                endedAfter.plus(AttendancePolicy.REMIND_BEFORE_DEADLINE), PageRequest.of(0, BATCH_SIZE))) {
            try {
                if (requester.request(postId, now)) {
                    requested++;
                }
            } catch (RuntimeException e) {
                // 한 모임의 실패가 나머지를 막지 않는다. 다음 주기에 다시 시도한다
                log.error("출석 기록 요청 실패 postId={}", postId, e);
            }
        }
        return requested;
    }
}
