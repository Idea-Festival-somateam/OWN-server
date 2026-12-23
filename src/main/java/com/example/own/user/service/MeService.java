package com.example.own.user.service;

import com.example.own.attendance.service.AttendanceRates;
import com.example.own.follow.service.FollowQuery;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.user.domain.User;
import com.example.own.user.dto.MeResponse;
import com.example.own.user.dto.SportPreferenceResponse;
import com.example.own.user.dto.VisibilityResponse;
import com.example.own.user.repository.UserRepository;
import java.util.List;
import com.example.own.review.service.SportRecordQuery;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 내 정보 조회 (PRD FR-PROF-01, contracts/api/02-profile.md의 GET /v1/me). */
@Service
public class MeService {

    private final UserRepository userRepository;
    private final FollowQuery followQuery;
    private final AttendanceRates attendanceRates;
    private final SportRecordQuery sportRecords;

    public MeService(UserRepository userRepository, FollowQuery followQuery, AttendanceRates attendanceRates,
                     SportRecordQuery sportRecords) {
        this.sportRecords = sportRecords;
        this.userRepository = userRepository;
        this.followQuery = followQuery;
        this.attendanceRates = attendanceRates;
    }

    /**
     * @param userId Access 토큰의 사용자 ID
     * @throws BusinessException USER_NOT_FOUND: 토큰은 맞지만 그 회원이 DB에 없을 때
     */
    @Transactional(readOnly = true)
    public MeResponse getMe(long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        List<SportPreferenceResponse> sports = user.getSports().stream()
                .map(SportPreferenceResponse::from)
                .toList();
        return new MeResponse(
                user.getId(),
                user.getNickname(),
                user.getProfileImageUrl(),
                user.getBio(),
                user.getBirthDate(),
                user.getGender(),
                VisibilityResponse.from(user),
                List.copyOf(user.getRegions()),
                sports,
                List.copyOf(user.getPreferredTimes()),
                attendanceRates.of(userId),
                sportRecords.of(user),
                followQuery.countFollowers(userId),
                followQuery.countFollowings(userId),
                userRepository.isOnboardingCompleted(userId));
    }
}
