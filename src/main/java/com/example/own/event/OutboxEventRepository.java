package com.example.own.event;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

interface OutboxEventRepository extends JpaRepository<OutboxEvent, Long> {

    Optional<OutboxEvent> findByEventId(String eventId);

    List<OutboxEvent> findTop100ByStatusAndNextAttemptAtLessThanEqualOrderByIdAsc(OutboxStatus status, Instant now);
}
