package com.example.own.grade.repository;

import com.example.own.grade.domain.AppliedGame;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AppliedGameRepository extends JpaRepository<AppliedGame, Long> {

    /**
     * 평가 기한이 끝났는데 아직 반영하지 않은 클럽 경기. 평가가 먼저 열린 것부터 준다. 기타 종목은 OWN 등급이 없다.
     *
     * @param recordedBefore 지금에서 평가 기간을 뺀 시각
     */
    @Query("""
            select s.postId from AttendanceSheet s, Post p
            where p.id = s.postId and s.recordedAt <= :recordedBefore
              and p.clubId is not null and p.status <> com.example.own.post.domain.PostStatus.CANCELLED
              and p.sport <> com.example.own.user.domain.Sport.OTHER
              and not exists (select 1 from AppliedGame g where g.postId = s.postId)
            order by s.recordedAt, s.postId
            """)
    List<Long> findUnappliedPostIds(@Param("recordedBefore") Instant recordedBefore, Pageable pageable);
}
