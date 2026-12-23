package com.example.own.review.dto;

import com.example.own.attendance.domain.AttendanceStatus;
import java.time.OffsetDateTime;
import java.util.List;

/** GET /v1/posts/{postId}/results. 평가하거나 투표하거나 댓글을 쓴 사람의 정보와 시간은 넣지 않는다 (PRD v2 BR-60). */
public record GameResultResponse(
        long postId,
        boolean finalized,
        OffsetDateTime reviewDeadlineAt,
        List<Person> mvps,
        List<Participant> participants) {

    public record Person(long userId, String nickname, String profileImageUrl) {
    }

    public record LevelCounts(int higher, int same, int lower) {
    }

    /** @param comments 볼 수 없으면 null */
    public record Participant(long userId, String nickname, String profileImageUrl, AttendanceStatus attendance,
                              Double performanceAverage, LevelCounts levelComparison, List<String> comments) {
    }
}
