package com.example.own.user.repository;

import com.example.own.user.domain.User;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<User, Long> {

    boolean existsByEmail(String email);

    /** @param nicknameKey Nicknames.key로 바꾼 값 */
    boolean existsByNicknameKey(String nicknameKey);
}
