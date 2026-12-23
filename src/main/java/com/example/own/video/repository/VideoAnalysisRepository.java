package com.example.own.video.repository;

import com.example.own.video.domain.VideoAnalysis;
import com.example.own.video.domain.VideoMotion;
import com.example.own.video.domain.VideoScores;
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
            where a.id in (select max(b.id) from VideoAnalysis b
                           where b.userId in :userIds and b.motion in :motions
                             and b.status = com.example.own.video.domain.VideoAnalysisStatus.DONE
                           group by b.userId, b.motion)
            order by a.id desc
            """)
    List<VideoAnalysis> findLatest(@Param("userIds") Collection<Long> userIds,
                                   @Param("motions") Collection<VideoMotion> motions);

    record UserScores(long userId, Integer ready, Integer motion, Integer balance, Integer finish) {

        public VideoScores scores() {
            return new VideoScores(ready, motion, balance, finish);
        }
    }

    /** {@link #findLatest}에서 점수만. 많은 회원을 한꺼번에 볼 때 쓴다 */
    @Query("""
            select new com.example.own.video.repository.VideoAnalysisRepository$UserScores(
                a.userId, a.ready, a.motionScore, a.balance, a.finish)
            from VideoAnalysis a
            where a.id in (select max(b.id) from VideoAnalysis b
                           where b.userId in :userIds and b.motion in :motions
                             and b.status = com.example.own.video.domain.VideoAnalysisStatus.DONE
                           group by b.userId, b.motion)
            """)
    List<UserScores> findLatestScores(@Param("userIds") Collection<Long> userIds,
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
