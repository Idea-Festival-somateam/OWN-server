package com.example.own.club.repository;

import com.example.own.club.domain.Club;
import jakarta.persistence.LockModeType;
import com.example.own.user.domain.Region;
import com.example.own.user.domain.Sport;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ClubRepository extends JpaRepository<Club, Long>, JpaSpecificationExecutor<Club> {

    /** @param nameKey ClubNames.key로 만든 값 */
    boolean existsByNameKey(String nameKey);

    /**
     * 클럽 행을 잠그고 읽는다 (SELECT ... FOR UPDATE). 정보 수정과 인원 변경이 같은 행을 잠가 차례대로 처리된다.
     * 트랜잭션에서 가장 먼저 부른다. 다른 조회를 먼저 하면 MySQL이 그때의 옛 값을 계속 보여 준다 (REPEATABLE READ).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Club c where c.id = :id")
    Optional<Club> findByIdForUpdate(@Param("id") long id);

    @Query("select c.id from Club c where c.id in :ids and c.sport = :sport order by c.id")
    List<Long> findIdsBySport(@Param("ids") Collection<Long> ids, @Param("sport") Sport sport);

    @Query("select c.id from Club c where c.sport = :sport and c.region in :regions order by c.id")
    List<Long> findIdsBySportAndRegions(@Param("sport") Sport sport, @Param("regions") Collection<Region> regions);
}
