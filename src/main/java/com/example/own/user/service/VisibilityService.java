package com.example.own.user.service;

import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.user.domain.User;
import com.example.own.user.dto.UpdateVisibilityRequest;
import com.example.own.user.dto.VisibilityResponse;
import com.example.own.user.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 성별·나이대·활동 지역 공개 설정 (PRD FR-PROF-05, BR-16, contracts/api/02-profile.md의 PATCH /v1/me/visibility). */
@Service
public class VisibilityService {

    private final UserRepository userRepository;

    public VisibilityService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    /**
     * @param userId Access 토큰의 사용자 ID
     * @return 바꾼 뒤의 공개 설정 셋
     * @throws BusinessException USER_NOT_FOUND: 토큰은 맞지만 그 회원이 DB에 없을 때
     */
    @Transactional
    public VisibilityResponse updateVisibility(long userId, UpdateVisibilityRequest request) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        user.changeVisibility(request.genderPublic(), request.agePublic(), request.regionPublic());
        userRepository.flush();
        return VisibilityResponse.from(user);
    }
}
