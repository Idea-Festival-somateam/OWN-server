package com.example.own.attendance.repository;

import com.example.own.attendance.domain.AttendanceSheet;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AttendanceSheetRepository extends JpaRepository<AttendanceSheet, Long> {

    Optional<AttendanceSheet> findByPostId(long postId);

    /**
     * 출석 기록 기한이 지났는데 아직 기록이 없는 클럽 모집글의 번호. 잠그지 않고 읽는 후보라서,
     * 실제로 처리할 때는 모집글을 잠그고 다시 확인한다.
     *
     * @param endedBefore 지금에서 기록 기간을 뺀 시각
     */
    @Query("""
            select p.id from Post p left join AttendanceSheet s on s.postId = p.id
            where p.clubId is not null and p.status <> com.example.own.post.domain.PostStatus.CANCELLED
              and p.endAt <= :endedBefore and s.recordedAt is null
            order by p.id
            """)
    List<Long> findUnrecordedPostIds(@Param("endedBefore") Instant endedBefore, Pageable pageable);

    /**
     * 끝난 모임 중 출석 기록 기한이나 평가 기한이 남은 것이 있는가 (PRD v2 BR-47).
     * 기록이 없으면 기한에 전원 출석이 되고 거기서부터 평가 기한을 센다. 자동 처리가 늦어도 같은 답이 나온다.
     *
     * @param recordedAfter 지금에서 평가 기간을 뺀 시각. 이보다 뒤에 기록했으면 평가 기한이 남았다
     * @param endedAfter    지금에서 기록 기간과 평가 기간을 뺀 시각
     */
    @Query("""
            select count(p) > 0 from Post p left join AttendanceSheet s on s.postId = p.id
            where p.clubId = :clubId and p.status <> com.example.own.post.domain.PostStatus.CANCELLED
              and p.endAt <= :now
              and (s.recordedAt > :recordedAfter or (s.recordedAt is null and p.endAt > :endedAfter))
            """)
    boolean existsOpenOfClub(@Param("clubId") long clubId, @Param("now") Instant now,
                             @Param("recordedAfter") Instant recordedAfter, @Param("endedAfter") Instant endedAfter);

    /**
     * 출석 기록 요청 알림을 보낼 모임. 잠그지 않고 읽는 후보다.
     *
     * @param endedAfter   지금에서 기록 기간을 뺀 시각. 기한이 지난 모임은 뺀다
     * @param remindBefore 이때까지 끝난 모임은 한 번 더 알린다
     */
    @Query("""
            select p.id from Post p left join AttendanceSheet s on s.postId = p.id
            where p.clubId is not null and p.status <> com.example.own.post.domain.PostStatus.CANCELLED
              and p.endAt <= :now and p.endAt > :endedAfter and s.recordedAt is null
              and (s.requestedAt is null or (p.endAt <= :remindBefore and s.remindedAt is null))
            order by p.id
            """)
    List<Long> findPostIdsToRequest(@Param("now") Instant now, @Param("endedAfter") Instant endedAfter,
                                    @Param("remindBefore") Instant remindBefore, Pageable pageable);

    /**
     * 평가가 끝났는데 MVP 알림을 아직 처리하지 않은 모임. 잠그지 않고 읽는 후보다.
     *
     * @param recordedBefore 지금에서 평가 기간을 뺀 시각
     */
    @Query("""
            select s.postId from AttendanceSheet s
            where s.recordedAt <= :recordedBefore and s.mvpNotifiedAt is null
            order by s.postId
            """)
    List<Long> findPostIdsToNotifyMvp(@Param("recordedBefore") Instant recordedBefore, Pageable pageable);

    @Modifying
    @Query("delete from AttendanceSheet s where s.postId = :postId")
    void deleteByPostId(@Param("postId") long postId);
}
