package com.example.own.post.repository;

import com.example.own.post.domain.Post;
import jakarta.persistence.LockModeType;
import java.util.Optional;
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
}
