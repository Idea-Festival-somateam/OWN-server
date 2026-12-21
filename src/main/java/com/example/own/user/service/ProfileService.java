package com.example.own.user.service;

import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.user.domain.Nicknames;
import com.example.own.user.domain.User;
import com.example.own.user.dto.MeResponse;
import com.example.own.user.dto.UpdateProfileRequest;
import com.example.own.user.repository.UserRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 닉네임·자기소개 수정 (PRD FR-PROF-02, BR-14, contracts/api/02-profile.md의 PATCH /v1/me/profile). 본인만 바꾼다. */
@Service
public class ProfileService {

    private final UserRepository userRepository;
    private final MeService meService;

    public ProfileService(UserRepository userRepository, MeService meService) {
        this.userRepository = userRepository;
        this.meService = meService;
    }

    /**
     * @param userId Access 토큰의 사용자 ID
     * @return 바꾼 뒤의 내 정보 (GET /v1/me와 같은 모양)
     * @throws BusinessException NICKNAME_DUPLICATED: 다른 회원이 쓰는 닉네임 (영문 대소문자만 달라도),
     *                           USER_NOT_FOUND: 토큰은 맞지만 그 회원이 DB에 없을 때
     */
    @Transactional
    public MeResponse updateProfile(long userId, UpdateProfileRequest request) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));

        if (request.nickname() != null) {
            String newKey = Nicknames.key(request.nickname());
            // 자기 닉네임과 같거나 대소문자만 다르면 중복이 아니다
            boolean takenByOther = !newKey.equals(Nicknames.key(user.getNickname()))
                    && userRepository.existsByNicknameKey(newKey);
            if (takenByOther) {
                throw new BusinessException(ErrorCode.NICKNAME_DUPLICATED);
            }
            user.changeNickname(request.nickname());
        }
        if (request.bio() != null) {
            user.changeBio(request.bio().isEmpty() ? null : request.bio());
        }

        try {
            // 같은 닉네임으로 동시에 바꾸면 위 확인을 둘 다 통과한다. 그때는 DB 유니크 제약이 하나만 남긴다.
            userRepository.flush();
        } catch (DataIntegrityViolationException e) {
            throw UserDuplicates.translate(e);
        }
        return meService.getMe(userId);
    }
}
