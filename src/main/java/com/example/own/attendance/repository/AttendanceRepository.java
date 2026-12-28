package com.example.own.attendance.repository;

import com.example.own.attendance.domain.Attendance;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AttendanceRepository extends JpaRepository<Attendance, Long> {

    List<Attendance> findByPostId(long postId);

    Optional<Attendance> findByPostIdAndUserId(long postId, long userId);

    @Modifying
    @Query("delete from Attendance a where a.postId = :postId")
    void deleteByPostId(@Param("postId") long postId);

    /**
     * 사람마다 최근 기록만 센다. 연락 후 불참은 뺀 뒤에 최근 기록을 고른다 (PRD v2 BR-66).
     * 최근은 모임이 끝난 시간으로 본다. 늦게 기록하거나 고쳐도 순서가 바뀌지 않는다.
     *
     * @param limit 한 사람마다 셀 최대 기록 수
     * @return 셀 기록이 있는 사람만 나온다
     */
    @Query("""
            select new com.example.own.attendance.repository.AttendanceRepository$RecentCount(
                r.userId, count(*),
                sum(case when r.status = com.example.own.attendance.domain.AttendanceStatus.NO_SHOW then 0L else 1L end),
                sum(case when r.status = com.example.own.attendance.domain.AttendanceStatus.LATE then 1L else 0L end))
            from (select a.userId as userId, a.status as status,
                         row_number() over (partition by a.userId order by p.endAt desc, p.id desc) as recentNo
                  from Attendance a join Post p on p.id = a.postId
                  where a.userId in :userIds
                    and a.status <> com.example.own.attendance.domain.AttendanceStatus.EXCUSED
                    and p.status <> com.example.own.post.domain.PostStatus.CANCELLED) r
            where r.recentNo <= :limit
            group by r.userId
            """)
    List<RecentCount> countRecent(@Param("userIds") Collection<Long> userIds, @Param("limit") long limit);

    /** @param attended 출석과 지각을 합친 수 */
    record RecentCount(long userId, long records, long attended, long late) {
    }
}
