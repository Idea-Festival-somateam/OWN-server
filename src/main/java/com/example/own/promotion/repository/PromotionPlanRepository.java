package com.example.own.promotion.repository;

import com.example.own.promotion.domain.PromotionPlan;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PromotionPlanRepository extends JpaRepository<PromotionPlan, Long> {

    @Modifying
    @Query("delete from PromotionPlan p where p.postId = :postId")
    void deleteByPostId(@Param("postId") long postId);
}
