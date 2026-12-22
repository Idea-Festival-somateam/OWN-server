package com.example.own.mypage.repository;

import com.example.own.mypage.domain.Activity;
import com.example.own.post.domain.Post;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ActivityRepository extends JpaRepository<Activity, Long> {

    /** 그 사람의 활동을 id 역순(최신순)으로. beforeId가 있으면 그보다 작은 id부터. 행은 [Activity, Post]다. */
    @Query("""
            select a, p from Activity a, Post p
            where p.id = a.postId and a.userId = :userId and (:beforeId is null or a.id < :beforeId)
            order by a.id desc
            """)
    List<Object[]> findPage(@Param("userId") long userId, @Param("beforeId") Long beforeId, Limit limit);

    /** 지운 모집글의 내역을 남기지 않는다 */
    @Modifying
    @Query("delete from Activity a where a.postId = :postId")
    int deleteByPostId(@Param("postId") long postId);
}
