package com.example.own.notification.repository;

import com.example.own.notification.domain.Notification;
import java.util.List;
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

    /** 본인 알림만 찾는다. 남의 알림이면 비어 있다 */
    Optional<Notification> findByIdAndUserId(long id, long userId);

    /** @return 읽음으로 바꾼 알림 수 */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Notification n set n.read = true where n.userId = :userId and n.read = false")
    int markAllRead(@Param("userId") long userId);
}
