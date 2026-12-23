package com.example.own.notification.repository;

import com.example.own.notification.domain.Notification;
import com.example.own.notification.domain.NotificationType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

    /** 받는 사람의 알림을 최신순(id 역순)으로. beforeId가 있으면 그보다 앞선 것만 (커서) */
    @Query("""
            select n from Notification n
            where n.userId = :userId and (:beforeId is null or n.id < :beforeId)
            order by n.id desc
            """)
    List<Notification> findPage(@Param("userId") long userId, @Param("beforeId") Long beforeId, Limit limit);

    long countByUserIdAndReadFalse(long userId);

    /** 주어진 사람 중 since부터 그 종류의 알림을 count개 이상 받은 사람 */
    @Query("""
            select n.userId from Notification n
            where n.userId in :userIds and n.type = :type and n.createdAt >= :since
            group by n.userId having count(n) >= :count
            """)
    Set<Long> findReceivedAtLeast(@Param("userIds") Collection<Long> userIds, @Param("type") NotificationType type,
                                  @Param("since") Instant since, @Param("count") long count);

    /** 본인 알림만 찾는다. 남의 알림이면 비어 있다 */
    Optional<Notification> findByIdAndUserId(long id, long userId);

    /** @return 읽음으로 바꾼 알림 수 */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Notification n set n.read = true where n.userId = :userId and n.read = false")
    int markAllRead(@Param("userId") long userId);
}
