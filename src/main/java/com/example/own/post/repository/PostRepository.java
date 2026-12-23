package com.example.own.post.repository;

import com.example.own.post.domain.Post;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PostRepository extends JpaRepository<Post, Long> {

    /**
     * 모집글 행을 잠그고 읽는다 (SELECT ... FOR UPDATE, PRD 13장).
     * 참가 취소, 정원 변경, 일정 변경, 삭제·모집 취소, 자동 마감·종료가 같은 행을 잠가 차례대로 처리된다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Post p where p.id = :id")
    Optional<Post> findByIdForUpdate(@Param("id") long id);

    /** 클럽 모집글이면 그 클럽. 잠글 순서를 정하려고 글을 잠그기 전에 읽는다. 개인 모집글이면 비어 있다. */
    @Query("select p.clubId from Post p where p.id = :id")
    Optional<Long> findClubId(@Param("id") long id);

    /** 끝나지 않은(모집 중, 모집 완료) 클럽 모집글이 있는가. 종료 시간이 지난 글은 자동 종료 전이라도 끝난 것으로 본다. */
    @Query("""
            select count(p) > 0 from Post p
            where p.clubId = :clubId and p.endAt > :now
              and p.status in (com.example.own.post.domain.PostStatus.OPEN, com.example.own.post.domain.PostStatus.CLOSED)
            """)
    boolean existsActiveOfClub(@Param("clubId") long clubId, @Param("now") Instant now);

    /** 그 사람이 확정 참가 중이고 아직 시작하지 않은 클럽 모집글 */
    @Query("""
            select p.id from Post p, Participation pa
            where pa.postId = p.id and p.clubId = :clubId and pa.userId = :userId
              and pa.status = com.example.own.participation.domain.ParticipationStatus.CONFIRMED
              and p.status <> com.example.own.post.domain.PostStatus.CANCELLED and p.startAt > :now
            order by p.id
            """)
    List<Long> findIdsToCancelOnKick(@Param("clubId") long clubId, @Param("userId") long userId,
                                     @Param("now") Instant now);

    /**
     * 마감·종료 시간이 지났는데 아직 상태가 안 바뀐 글의 번호. 잠그지 않고 읽는 후보라서,
     * 실제로 바꿀 때는 {@link #findByIdForUpdate}로 잠그고 상태를 다시 확인한다.
     */
    @Query("""
            select p.id from Post p
            where (p.status = com.example.own.post.domain.PostStatus.OPEN and p.deadlineAt <= :now)
               or (p.status in (com.example.own.post.domain.PostStatus.OPEN, com.example.own.post.domain.PostStatus.CLOSED)
                   and p.endAt <= :now)
            order by p.id
            """)
    List<Long> findDueIds(@Param("now") Instant now, Pageable pageable);

    /** 인원이 모자라는지 볼 시간이 된 글 (PRD v2 BR-86). 잠그지 않고 읽는 후보다. */
    @Query("""
            select p.id from Post p
            where p.status in (com.example.own.post.domain.PostStatus.OPEN, com.example.own.post.domain.PostStatus.CLOSED)
              and p.shortageCheckAt <= :now
            order by p.id
            """)
    List<Long> findShortageCheckIds(@Param("now") Instant now, Pageable pageable);

    /** 모집글들의 첫 번째 사진 (목록의 thumbnailUrl). 사진이 없는 글은 나오지 않는다. 결과는 [글 번호, 사진 주소]다. */
    @Query("select p.id, img from Post p join p.imageUrls img where p.id in :ids and index(img) = 0")
    List<Object[]> findThumbnails(@Param("ids") Collection<Long> ids);
}
