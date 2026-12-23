package com.example.own.club.repository;

import com.example.own.club.domain.ClubAllianceRequest;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ClubAllianceRequestRepository extends JpaRepository<ClubAllianceRequest, Long> {

    /** @param pendingPair ClubAllianceRequest.pairOf로 만든 값. 기한이 지났을 수 있으니 statusAt으로 한 번 더 확인한다 */
    Optional<ClubAllianceRequest> findByPendingPair(String pendingPair);

    /** 그 클럽이 받은 요청. 보낸 요청이거나 다른 클럽의 요청이면 비어 있다 */
    Optional<ClubAllianceRequest> findByIdAndToClubId(long id, long toClubId);

    /** 두 클럽을 잠그기 전에 상대 클럽만 먼저 알아낸다 */
    @Query("select r.fromClubId from ClubAllianceRequest r where r.id = :id and r.toClubId = :toClubId")
    Optional<Long> findFromClubId(@Param("id") long id, @Param("toClubId") long toClubId);

    /** 받은 요청 중 대기 중인 것을 최근에 보낸 순으로. 기한이 지난 것은 뺀다 */
    @Query("""
            select r from ClubAllianceRequest r
            where r.toClubId = :clubId and r.status = com.example.own.club.domain.AllianceRequestStatus.PENDING
              and r.expiresAt > :now
            order by r.createdAt desc, r.id desc
            """)
    Page<ClubAllianceRequest> findWaiting(@Param("clubId") long clubId, @Param("now") Instant now, Pageable pageable);

    /** 보낸 요청을 처리된 것까지 최근에 보낸 순으로 */
    Page<ClubAllianceRequest> findByFromClubIdOrderByCreatedAtDescIdDesc(long fromClubId, Pageable pageable);

    /** 클럽을 해체할 때 보낸 요청과 받은 요청을 처리된 기록까지 지운다 */
    @Modifying
    @Query("delete from ClubAllianceRequest r where r.fromClubId = :clubId or r.toClubId = :clubId")
    void deleteAllOfClub(@Param("clubId") long clubId);
}
