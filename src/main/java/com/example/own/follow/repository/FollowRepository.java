package com.example.own.follow.repository;

import com.example.own.follow.domain.Follow;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import org.springframework.data.domain.Limit;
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

    @Query("select f.follower.id from Follow f where f.followee.id = :userId")
    Set<Long> findFollowerIds(@Param("userId") long userId);

    /** userId의 팔로잉 수 */
    @Query("select count(f) from Follow f where f.follower.id = :userId")
    long countFollowings(@Param("userId") long userId);

    /**
     * userId의 팔로워를 최근에 팔로우한 순(id 역순)으로. beforeId가 있으면 그보다 작은 id만.
     * excludedIds에 있는 사람은 처음부터 뺀다 (보는 사람과 차단 관계인 사람). 비어 있어도 된다.
     */
    @Query("""
            select f from Follow f join fetch f.follower u
            where f.followee.id = :userId and (:beforeId is null or f.id < :beforeId)
              and u.id not in :excludedIds
            order by f.id desc
            """)
    List<Follow> findFollowerPage(@Param("userId") long userId, @Param("beforeId") Long beforeId,
                                  @Param("excludedIds") Collection<Long> excludedIds, Limit limit);

    /** userId의 팔로잉을 최근에 팔로우한 순(id 역순)으로. 나머지는 {@link #findFollowerPage}와 같다. */
    @Query("""
            select f from Follow f join fetch f.followee u
            where f.follower.id = :userId and (:beforeId is null or f.id < :beforeId)
              and u.id not in :excludedIds
            order by f.id desc
            """)
    List<Follow> findFollowingPage(@Param("userId") long userId, @Param("beforeId") Long beforeId,
                                   @Param("excludedIds") Collection<Long> excludedIds, Limit limit);

    /** ids 가운데 followerId가 팔로우 중인 사람. 목록의 isFollowing을 한 번에 구할 때 쓴다 */
    @Query("select f.followee.id from Follow f where f.follower.id = :followerId and f.followee.id in :ids")
    List<Long> findFolloweeIdsIn(@Param("followerId") long followerId, @Param("ids") Collection<Long> ids);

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
