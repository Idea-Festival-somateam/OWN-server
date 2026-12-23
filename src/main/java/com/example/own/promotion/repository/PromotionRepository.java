package com.example.own.promotion.repository;

import com.example.own.promotion.domain.Promotion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PromotionRepository extends JpaRepository<Promotion, Long> {

    @Modifying
    @Query("delete from Promotion p where p.postId = :postId")
    void deleteByPostId(@Param("postId") long postId);
}
