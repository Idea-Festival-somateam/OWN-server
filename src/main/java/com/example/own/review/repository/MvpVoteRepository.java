package com.example.own.review.repository;

import com.example.own.review.domain.MvpVote;
import com.example.own.user.domain.Sport;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MvpVoteRepository extends JpaRepository<MvpVote, Long> {

    List<MvpVote> findByPostId(long postId);

    Optional<MvpVote> findByPostIdAndVoterId(long postId, long voterId);

    /** 한 경기에서 한 사람이 받은 유효한 표 수 */
    record Tally(long postId, Sport sport, String sportOther, long targetId, long votes) {
    }

    /**
     * 그 사람이 표를 받은 경기들의 사람별 표 수. 평가 기한이 끝났고, 투표한 사람과 받은 사람이 모두 출석한 표만 센다.
     */
    @Query("""
            select new com.example.own.review.repository.MvpVoteRepository$Tally(
                v.postId, p.sport, p.sportOther, v.targetId, count(v.id))
            from MvpVote v, Post p, AttendanceSheet s, Attendance voter, Attendance receiver
            where v.postId in (select mine.postId from MvpVote mine where mine.targetId = :userId)
              and p.id = v.postId and s.postId = v.postId and s.recordedAt <= :recordedBefore
              and p.status <> com.example.own.post.domain.PostStatus.CANCELLED
              and voter.postId = v.postId and voter.userId = v.voterId
              and voter.status in (com.example.own.attendance.domain.AttendanceStatus.PRESENT,
                                   com.example.own.attendance.domain.AttendanceStatus.LATE)
              and receiver.postId = v.postId and receiver.userId = v.targetId
              and receiver.status in (com.example.own.attendance.domain.AttendanceStatus.PRESENT,
                                      com.example.own.attendance.domain.AttendanceStatus.LATE)
            group by v.postId, p.sport, p.sportOther, v.targetId
            """)
    List<Tally> findTalliesOfGamesVotedFor(@Param("userId") long userId,
                                           @Param("recordedBefore") Instant recordedBefore);
}
