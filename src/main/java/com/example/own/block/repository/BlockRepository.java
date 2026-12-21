package com.example.own.block.repository;

import com.example.own.block.domain.Block;
import java.util.List;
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
}
