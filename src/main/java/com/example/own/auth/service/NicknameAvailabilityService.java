package com.example.own.auth.service;

import com.example.own.user.domain.Nicknames;
import com.example.own.user.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 화면 안내용 닉네임 중복 확인. 실제 중복은 가입·프로필 수정 때 다시 검사한다 (contracts/api/01-auth.md). */
@Service
public class NicknameAvailabilityService {

    private final UserRepository userRepository;

    public NicknameAvailabilityService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public boolean isAvailable(String nickname) {
        return !userRepository.existsByNicknameKey(Nicknames.key(nickname));
    }
}
