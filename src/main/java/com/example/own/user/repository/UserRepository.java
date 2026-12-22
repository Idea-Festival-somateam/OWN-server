package com.example.own.user.repository;

import com.example.own.user.domain.User;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface UserRepository extends JpaRepository<User, Long> {

    /**
     * 회원 행에 쓰기 락(SELECT ... FOR UPDATE)을 잡고 읽는다. 트랜잭션이 끝날 때까지 같은 회원을 잡으려는 요청은 기다린다.
     * 선호 조건 덮어쓰기처럼 목록을 통째로 바꿀 때 쓴다. 트랜잭션의 첫 조회로 불러야 앞 요청이 커밋한 목록을 읽는다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :userId")
    Optional<User> findByIdForUpdate(@Param("userId") Long userId);

    /** @param nicknameKey Nicknames.key로 바꾼 값 */
    Optional<User> findByNicknameKey(String nicknameKey);

    /** @param nicknameKey Nicknames.key로 바꾼 값 */
    boolean existsByNicknameKey(String nicknameKey);

    /**
     * 관심 종목과 활동 지역을 하나 이상씩 설정했는지 (contracts/api/01-auth.md의 onboardingCompleted).
     * 로그인 응답과 내 정보가 같은 기준을 쓰도록 이 쿼리 하나로만 판단한다. 선호 시간은 기준에 넣지 않는다.
     * 사용자가 없으면 false.
     */
    @Query("""
            select case when count(u) > 0 then true else false end from User u
            where u.id = :userId and u.regions is not empty and u.sports is not empty
            """)
    boolean isOnboardingCompleted(@Param("userId") Long userId);

    /**
     * 프로필 사진 주소만 바꾼다. S3 업로드가 끝난 뒤 짧은 트랜잭션으로 부른다.
     *
     * @return 바꾼 행 수. 사용자가 없으면 0
     */
    @Transactional
    @Modifying(clearAutomatically = true)
    @Query("update User u set u.profileImageUrl = :url where u.id = :userId")
    int updateProfileImageUrl(@Param("userId") Long userId, @Param("url") String url);
}
