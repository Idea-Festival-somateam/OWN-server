package com.example.own.block.repository;

import com.example.own.block.domain.Block;
import java.util.List;
import java.util.Collection;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BlockRepository extends JpaRepository<Block, Long> {

    @Query("select b from Block b join fetch b.blocked where b.blocker.id = :blockerId and b.blocked.id = :blockedId")
    Optional<Block> findWithBlocked(@Param("blockerId") long blockerId, @Param("blockedId") long blockedId);

    /** blocker의 차단을 최근 순(id 역순)으로. beforeId가 있으면 그보다 작은 id만. */
    @Query("""
            select b from Block b join fetch b.blocked
            where b.blocker.id = :blockerId and (:beforeId is null or b.id < :beforeId)
            order by b.id desc
            """)
    List<Block> findPage(@Param("blockerId") long blockerId, @Param("beforeId") Long beforeId, Limit limit);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from Block b where b.blocker.id = :blockerId and b.blocked.id = :blockedId")
    int deleteBlock(@Param("blockerId") long blockerId, @Param("blockedId") long blockedId);

    /** 어느 쪽으로든 차단이 있는가. blocker_id 쪽은 유니크 제약의 인덱스, blocked_id 쪽은 외래 키 인덱스를 탄다. */
    @Query("""
            select count(b) > 0 from Block b
            where (b.blocker.id = :userId and b.blocked.id = :otherId)
               or (b.blocker.id = :otherId and b.blocked.id = :userId)
            """)
    boolean existsBetween(@Param("userId") long userId, @Param("otherId") long otherId);

    /** ids 가운데 userId가 차단한 사람 */
    @Query("select b.blocked.id from Block b where b.blocker.id = :userId and b.blocked.id in :ids")
    List<Long> findBlockedIn(@Param("userId") long userId, @Param("ids") Collection<Long> ids);

    /** ids 가운데 userId를 차단한 사람 */
    @Query("select b.blocker.id from Block b where b.blocked.id = :userId and b.blocker.id in :ids")
    List<Long> findBlockersIn(@Param("userId") long userId, @Param("ids") Collection<Long> ids);

    /** userId가 차단한 사람 전부 */
    @Query("select b.blocked.id from Block b where b.blocker.id = :userId")
    List<Long> findBlockedIds(@Param("userId") long userId);

    /** userId를 차단한 사람 전부 */
    @Query("select b.blocker.id from Block b where b.blocked.id = :userId")
    List<Long> findBlockerIds(@Param("userId") long userId);
}
