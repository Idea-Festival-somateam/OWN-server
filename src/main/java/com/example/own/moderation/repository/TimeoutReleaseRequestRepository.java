package com.example.own.moderation.repository;

import com.example.own.moderation.domain.ReleaseRequestStatus;
import com.example.own.moderation.domain.TimeoutReleaseRequest;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TimeoutReleaseRequestRepository extends JpaRepository<TimeoutReleaseRequest, Long> {

    /** 다른 클럽의 요청이면 비어 있다. */
    Optional<TimeoutReleaseRequest> findByIdAndClubId(long id, long clubId);

    /** 풀기와 그대로가 쓴다. 그 사이에 새 타임아웃을 받아 만료되는 일과 겹치지 않게 행을 잠근다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from TimeoutReleaseRequest r where r.id = :id and r.clubId = :clubId")
    Optional<TimeoutReleaseRequest> findForUpdate(@Param("id") long id, @Param("clubId") long clubId);

    boolean existsByStrikeIdAndClubId(long strikeId, long clubId);

    boolean existsByStrikeIdAndClubIdAndStatus(long strikeId, long clubId, ReleaseRequestStatus status);

    List<TimeoutReleaseRequest> findByStrikeIdOrderById(long strikeId);

    /** 클럽의 대기 중인 요청을 먼저 보낸 순으로. 타임아웃이 끝난 것은 뺀다. */
    @Query("""
            select r from TimeoutReleaseRequest r
            where r.clubId = :clubId
              and r.status = com.example.own.moderation.domain.ReleaseRequestStatus.PENDING
              and r.timeoutUntil > :now
            order by r.id
            """)
    Page<TimeoutReleaseRequest> findWaiting(@Param("clubId") long clubId, @Param("now") Instant now,
                                            Pageable pageable);

    /** 새 타임아웃을 받으면 앞의 타임아웃에 보낸 요청은 풀 것이 없다 */
    @Modifying
    @Query("""
            update TimeoutReleaseRequest r
            set r.status = com.example.own.moderation.domain.ReleaseRequestStatus.EXPIRED
            where r.userId = :userId and r.status = com.example.own.moderation.domain.ReleaseRequestStatus.PENDING
            """)
    void expireAllOfUser(@Param("userId") long userId);

    /** 클럽을 나가거나 강퇴됐을 때 */
    @Modifying
    @Query("""
            update TimeoutReleaseRequest r
            set r.status = com.example.own.moderation.domain.ReleaseRequestStatus.EXPIRED
            where r.clubId = :clubId and r.userId = :userId
              and r.status = com.example.own.moderation.domain.ReleaseRequestStatus.PENDING
            """)
    void expireOfMember(@Param("clubId") long clubId, @Param("userId") long userId);

    /** 클럽을 해체할 때 */
    @Modifying
    @Query("delete from TimeoutReleaseRequest r where r.clubId = :clubId")
    void deleteAllOfClub(@Param("clubId") long clubId);
}
