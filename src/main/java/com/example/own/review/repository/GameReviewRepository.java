package com.example.own.review.repository;

import com.example.own.review.domain.GameReview;
import com.example.own.review.domain.LevelComparison;
import com.example.own.user.domain.Sport;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GameReviewRepository extends JpaRepository<GameReview, Long> {

    List<GameReview> findByPostId(long postId);

    Optional<GameReview> findByPostIdAndReviewerIdAndTargetId(long postId, long reviewerId, long targetId);

    /** 프로필 합계에 쓰는 받은 평가 한 건. 쓴 사람은 담지 않는다. */
    record Received(long postId, Sport sport, String sportOther, Integer performance, LevelComparison levelComparison) {
    }

    /**
     * 평가 기한이 끝난 경기에서 받은 평가. 쓴 사람과 받은 사람이 모두 출석(출석, 지각)한 것만 센다 (BR-58, BR-59).
     *
     * @param recordedBefore 지금에서 평가 기간을 뺀 시각
     */
    @Query("""
            select new com.example.own.review.repository.GameReviewRepository$Received(
                r.postId, p.sport, p.sportOther, r.performance, r.levelComparison)
            from GameReview r, Post p, AttendanceSheet s, Attendance writer, Attendance receiver
            where r.targetId = :userId and p.id = r.postId and s.postId = r.postId
              and s.recordedAt <= :recordedBefore and p.status <> com.example.own.post.domain.PostStatus.CANCELLED
              and writer.postId = r.postId and writer.userId = r.reviewerId
              and writer.status in (com.example.own.attendance.domain.AttendanceStatus.PRESENT,
                                    com.example.own.attendance.domain.AttendanceStatus.LATE)
              and receiver.postId = r.postId and receiver.userId = r.targetId
              and receiver.status in (com.example.own.attendance.domain.AttendanceStatus.PRESENT,
                                      com.example.own.attendance.domain.AttendanceStatus.LATE)
              and (r.performance is not null or r.levelComparison is not null)
            """)
    List<Received> findReceived(@Param("userId") long userId, @Param("recordedBefore") Instant recordedBefore);
}
