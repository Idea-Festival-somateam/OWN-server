package com.example.own.user.service;

import com.example.own.attendance.service.AttendanceRates;
import com.example.own.follow.service.FollowQuery;
import com.example.own.global.config.ClockConfig;
import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.user.domain.Ages;
import com.example.own.user.domain.User;
import com.example.own.user.dto.SportPreferenceResponse;
import com.example.own.user.dto.UserPublicResponse;
import com.example.own.user.repository.UserRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import com.example.own.review.service.SportRecordQuery;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 다른 사람 공개 프로필 조회 (PRD FR-PROF-01, BR-16, contracts/api/02-profile.md의 GET /v1/users/{userId}).
 * 토큰 없이도 볼 수 있다. 본인 프로필을 이 API로 봐도 공개 설정을 똑같이 적용한다 (본인 정보 전체는 GET /v1/me).
 */
@Service
public class UserProfileService {

    private final UserRepository userRepository;
    private final FollowQuery followQuery;
    private final Clock clock;
    private final AttendanceRates attendanceRates;
    private final SportRecordQuery sportRecords;

    public UserProfileService(UserRepository userRepository, FollowQuery followQuery, Clock clock,
                              AttendanceRates attendanceRates,
                              SportRecordQuery sportRecords) {
        this.sportRecords = sportRecords;
        this.userRepository = userRepository;
        this.followQuery = followQuery;
        this.clock = clock;
        this.attendanceRates = attendanceRates;
    }

    /**
     * @param userId   보려는 사람
     * @param viewerId 보는 사람(Access 토큰의 사용자). 로그인하지 않았으면 null
     * @throws BusinessException USER_NOT_FOUND: 없는 사용자
     */
    @Transactional(readOnly = true)
    public UserPublicResponse getPublicProfile(long userId, Long viewerId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        LocalDate today = LocalDate.now(clock.withZone(ClockConfig.SEOUL));
        List<SportPreferenceResponse> sports = user.getSports().stream()
                .map(SportPreferenceResponse::from)
                .toList();
        return new UserPublicResponse(
                user.getId(),
                user.getNickname(),
                user.getProfileImageUrl(),
                user.getBio(),
                user.isRegionPublic() ? List.copyOf(user.getRegions()) : null,
                sports,
                user.isGenderPublic() ? user.getGender() : null,
                user.isAgePublic() && user.getBirthDate() != null ? Ages.ageGroup(user.getBirthDate(), today) : null,
                attendanceRates.of(userId),
                sportRecords.of(user),
                followQuery.countFollowers(userId),
                followQuery.countFollowings(userId),
                // 로그인하지 않았거나 본인 프로필이면 false
                followQuery.isFollowing(viewerId, userId));
    }
}
