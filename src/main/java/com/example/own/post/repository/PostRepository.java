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

    /** 모집글들의 첫 번째 사진 (목록의 thumbnailUrl). 사진이 없는 글은 나오지 않는다. 결과는 [글 번호, 사진 주소]다. */
    @Query("select p.id, img from Post p join p.imageUrls img where p.id in :ids and index(img) = 0")
    List<Object[]> findThumbnails(@Param("ids") Collection<Long> ids);
}
