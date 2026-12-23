package com.example.own.moderation.repository;

import com.example.own.moderation.domain.FlaggedContent;
import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface FlaggedContentRepository extends JpaRepository<FlaggedContent, Long> {

    /** @param after 이 시각보다 뒤에 걸린 것만. 지우는 작업이 늦어도 보관 기간이 지난 원문은 주지 않는다 */
    List<FlaggedContent> findByStrikeIdAndFlaggedAtAfterOrderById(long strikeId, Instant after);

    @Transactional
    @Modifying
    @Query("delete from FlaggedContent c where c.flaggedAt <= :before")
    int purge(@Param("before") Instant before);
}
