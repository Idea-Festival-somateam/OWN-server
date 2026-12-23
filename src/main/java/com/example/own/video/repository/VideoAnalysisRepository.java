package com.example.own.video.repository;

import com.example.own.video.domain.VideoAnalysis;
import com.example.own.video.domain.VideoMotion;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface VideoAnalysisRepository extends JpaRepository<VideoAnalysis, Long> {

    Optional<VideoAnalysis> findByIdAndUserId(long id, long userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from VideoAnalysis a where a.id = :id")
    Optional<VideoAnalysis> findByIdForUpdate(@Param("id") long id);

    /** 동작마다 가장 나중에 보낸 분석의 결과 하나. 최근에 분석한 순 */
    @Query("""
            select a from VideoAnalysis a
            where a.userId in :userIds and a.motion in :motions
              and a.status = com.example.own.video.domain.VideoAnalysisStatus.DONE
              and not exists (select 1 from VideoAnalysis later
                              where later.userId = a.userId and later.motion = a.motion
                                and later.status = com.example.own.video.domain.VideoAnalysisStatus.DONE
                                and later.id > a.id)
            order by a.id desc
            """)
    List<VideoAnalysis> findLatest(@Param("userIds") Collection<Long> userIds,
                                   @Param("motions") Collection<VideoMotion> motions);

    /** 끝나지 않은 채 남은 분석 */
    @Query("""
            select a.id from VideoAnalysis a
            where a.status = com.example.own.video.domain.VideoAnalysisStatus.ANALYZING and a.createdAt < :before
            order by a.id
            """)
    List<Long> findUnfinished(@Param("before") Instant before);

    /** 분석 중인 것은 지우지 않는다 */
    @Modifying
    @Query("""
            delete from VideoAnalysis a
            where a.userId = :userId and a.motion = :motion
              and a.status <> com.example.own.video.domain.VideoAnalysisStatus.ANALYZING
            """)
    void deleteFinished(@Param("userId") long userId, @Param("motion") VideoMotion motion);
}
