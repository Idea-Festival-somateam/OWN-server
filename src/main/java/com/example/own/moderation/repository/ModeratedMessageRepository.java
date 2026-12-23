package com.example.own.moderation.repository;

import com.example.own.moderation.domain.ModeratedMessage;
import java.time.Instant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface ModeratedMessageRepository extends JpaRepository<ModeratedMessage, Long> {

    @Transactional
    @Modifying
    @Query("delete from ModeratedMessage m where m.checkedAt <= :before")
    int purge(@Param("before") Instant before);
}
