package com.example.own.review.service;

import com.example.own.attendance.domain.Attendance;
import com.example.own.attendance.domain.AttendancePolicy;
import com.example.own.attendance.domain.AttendanceSheet;
import com.example.own.attendance.domain.AttendanceStatus;
import com.example.own.attendance.repository.AttendanceRepository;
import com.example.own.attendance.repository.AttendanceSheetRepository;
import com.example.own.attendance.service.GameParticipants;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.post.domain.Post;
import com.example.own.post.domain.PostStatus;
import com.example.own.review.domain.MvpVote;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** 평가와 결과에서 보는 경기 하나: 참가자, 출석, 평가 기간 (contracts/api/10-game-record.md) */
@Component
class GameRecords {

    private final AttendanceSheetRepository sheets;
    private final AttendanceRepository attendances;
    private final GameParticipants participants;

    GameRecords(AttendanceSheetRepository sheets, AttendanceRepository attendances, GameParticipants participants) {
        this.sheets = sheets;
        this.attendances = attendances;
        this.participants = participants;
    }

    /**
     * @param openedAt 평가가 열린 시각. 출석을 아직 기록하지 않았으면 null
     * @param statuses 경기 참가자(작성자가 처음, 그다음 신청 순)의 출석 상태. 기록 전이면 값이 null
     */
    record Game(Post post, Instant openedAt, Map<Long, AttendanceStatus> statuses) {

        Instant deadline() {
            return openedAt == null ? null : openedAt.plus(AttendancePolicy.REVIEW_PERIOD);
        }

        boolean finalized(Instant now) {
            return openedAt != null && !now.isBefore(deadline());
        }

        boolean attended(long userId) {
            AttendanceStatus status = statuses.get(userId);
            return status == AttendanceStatus.PRESENT || status == AttendanceStatus.LATE;
        }

        /** 표를 가장 많이 받은 사람. 동점이면 모두 뽑고, 출석한 사람끼리의 표만 센다 (BR-59, BR-61) */
        List<Long> mvps(List<MvpVote> votes) {
            Map<Long, Long> tally = votes.stream()
                    .filter(vote -> attended(vote.getVoterId()) && attended(vote.getTargetId()))
                    .collect(Collectors.groupingBy(MvpVote::getTargetId, Collectors.counting()));
            long top = tally.values().stream().mapToLong(Long::longValue).max().orElse(0);
            return statuses.keySet().stream().filter(id -> top > 0 && tally.getOrDefault(id, 0L) == top).toList();
        }
    }

    /** @throws BusinessException NO_GAME_RECORD: 개인 모집글이거나 모집 취소된 글 */
    Game of(Post post) {
        if (post.getClubId() == null || post.getStatus() == PostStatus.CANCELLED) {
            throw new BusinessException(ErrorCode.NO_GAME_RECORD);
        }
        Instant openedAt = sheets.findByPostId(post.getId()).map(AttendanceSheet::getRecordedAt).orElse(null);
        Map<Long, AttendanceStatus> recorded = attendances.findByPostId(post.getId()).stream()
                .collect(Collectors.toMap(Attendance::getUserId, Attendance::getStatus));
        Map<Long, AttendanceStatus> statuses = new LinkedHashMap<>();
        participants.of(post).userIds().forEach(userId -> statuses.put(userId, recorded.get(userId)));
        return new Game(post, openedAt, statuses);
    }
}
