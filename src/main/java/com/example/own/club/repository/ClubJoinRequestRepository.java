package com.example.own.club.repository;

import com.example.own.club.domain.ClubJoinRequest;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ClubJoinRequestRepository extends JpaRepository<ClubJoinRequest, Long> {

    /** 다른 클럽의 신청이면 비어 있다. */
    Optional<ClubJoinRequest> findByIdAndClubId(long id, long clubId);

    /** 그 사람의 PENDING 신청. 클럽마다 하나뿐이다. 기한이 지났을 수 있으니 isWaiting으로 한 번 더 확인한다. */
    Optional<ClubJoinRequest> findByClubIdAndPendingUserId(long clubId, long userId);

    /** 클럽의 대기 중인 신청을 먼저 신청한 순으로. 기한이 지난 것은 뺀다. */
    @Query("""
            select r from ClubJoinRequest r
            where r.clubId = :clubId and r.status = com.example.own.club.domain.ClubJoinRequestStatus.PENDING
              and r.expiresAt > :now
            order by r.id
            """)
    Page<ClubJoinRequest> findWaiting(@Param("clubId") long clubId, @Param("now") Instant now, Pageable pageable);

    /** 그 사람의 대기 중인 신청을 최근에 신청한 순으로. 기한이 지난 것은 뺀다. */
    @Query("""
            select r from ClubJoinRequest r
            where r.pendingUserId = :userId and r.expiresAt > :now
            order by r.createdAt desc, r.id desc
            """)
    Page<ClubJoinRequest> findMyWaiting(@Param("userId") long userId, @Param("now") Instant now, Pageable pageable);

    /** 기한이 지났는데 아직 PENDING인 신청을 오래된 순으로 */
    @Query("""
            select r from ClubJoinRequest r
            where r.status = com.example.own.club.domain.ClubJoinRequestStatus.PENDING and r.expiresAt <= :now
            order by r.expiresAt, r.id
            """)
    List<ClubJoinRequest> findOverdue(@Param("now") Instant now, Pageable pageable);

    /** 클럽을 해체할 때 처리된 기록까지 지운다 */
    @Modifying
    @Query("delete from ClubJoinRequest r where r.clubId = :clubId")
    void deleteAllOfClub(@Param("clubId") long clubId);
}
