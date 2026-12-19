package com.example.own.user.repository;

import com.example.own.user.domain.User;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<User, Long> {

    boolean existsByEmail(String email);

    Optional<User> findByEmail(String email);

    /** @param nicknameKey Nicknames.key로 바꾼 값 */
    boolean existsByNicknameKey(String nicknameKey);
}
