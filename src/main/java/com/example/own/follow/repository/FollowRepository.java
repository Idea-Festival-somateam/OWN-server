package com.example.own.follow.repository;

import com.example.own.follow.domain.Follow;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface FollowRepository extends JpaRepository<Follow, Long> {

    @Query("select count(f) > 0 from Follow f where f.follower.id = :followerId and f.followee.id = :followeeId")
    boolean existsFollow(@Param("followerId") long followerId, @Param("followeeId") long followeeId);

    /** userId의 팔로워 수 */
    @Query("select count(f) from Follow f where f.followee.id = :userId")
    long countFollowers(@Param("userId") long userId);

    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from Follow f where f.follower.id = :followerId and f.followee.id = :followeeId")
    int deleteFollow(@Param("followerId") long followerId, @Param("followeeId") long followeeId);

    /** 두 사람 사이의 팔로우를 양쪽 모두 지운다 (차단할 때, PRD BR-25). 트랜잭션 밖(FollowService.follow)에서도 부른다 */
    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            delete from Follow f
            where (f.follower.id = :userId and f.followee.id = :otherId)
               or (f.follower.id = :otherId and f.followee.id = :userId)
            """)
    int deleteBetween(@Param("userId") long userId, @Param("otherId") long otherId);
}
