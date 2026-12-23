package com.example.own.notification.repository;

import com.example.own.notification.domain.NotificationSetting;
import java.util.Collection;
import java.util.Set;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NotificationSettingRepository extends JpaRepository<NotificationSetting, Long> {

    @Query("select s.userId from NotificationSetting s where s.userId in :userIds and s.promotedPost = false")
    Set<Long> findPromotedPostOff(@Param("userIds") Collection<Long> userIds);

    @Query("select s.userId from NotificationSetting s where s.userId in :userIds and s.clubPromotion = false")
    Set<Long> findClubPromotionOff(@Param("userIds") Collection<Long> userIds);
}
