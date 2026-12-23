package com.example.own.post.domain;

import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.global.error.ErrorResponse.Detail;
import com.example.own.user.domain.Sport;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;

/**
 * 모집글 작성 규칙 검증 (PRD BR-01~04, BR-18, contracts/api/03-posts.md POST /v1/posts).
 * 시간은 호출하는 쪽이 주입받은 Clock으로 구한 now를 넘긴다.
 */
public final class PostPolicy {

    public static final int MIN_CAPACITY = 2;
    public static final int MAX_CAPACITY = 50;
    public static final Duration MAX_START_AHEAD = Duration.ofDays(30);
    public static final int MAX_IMAGES = 3;
    public static final int MAX_IMAGE_URL_LENGTH = 500;
    public static final int SPORT_OTHER_MIN = 2;
    public static final int SPORT_OTHER_MAX = 20;
    public static final Set<Integer> ATTENDANCE_RATE_MINS = Set.of(50, 70, 90);

    private PostPolicy() {
    }

    /**
     * 시작 시간은 현재 이후, 30일 이내. 종료 시간은 시작 시간보다 뒤. 마감 시간은 시작 시간 이전(같아도 된다).
     *
     * @param deadlineAt 비어 있으면(null) 시작 시간에 마감되므로 검사하지 않는다
     */
    public static void validateSchedule(Instant now, Instant startAt, Instant endAt, Instant deadlineAt) {
        if (!startAt.isAfter(now)) {
            throw invalidSchedule("startAt", "START_IN_PAST");
        }
        if (startAt.isAfter(now.plus(MAX_START_AHEAD))) {
            throw invalidSchedule("startAt", "START_TOO_FAR");
        }
        if (!endAt.isAfter(startAt)) {
            throw invalidSchedule("endAt", "END_BEFORE_START");
        }
        if (deadlineAt != null && deadlineAt.isAfter(startAt)) {
            throw invalidSchedule("deadlineAt", "DEADLINE_AFTER_START");
        }
    }

    /**
     * 일정 변경 검사 (PRD BR-03, BR-05). 시작 시간은 현재 값에서 바꿀 때만 '현재 이후, 30일 이내'를 본다.
     * 모임이 이미 시작한 뒤에 장소나 종료 시간만 바꾸는 요청이 막히면 안 되기 때문이다.
     * 종료 시간은 시작 시간보다 뒤, 마감 시간은 시작 시간 이전이어야 한다.
     */
    public static void validateScheduleChange(Instant now, Instant currentStartAt, Instant startAt, Instant endAt,
                                              Instant deadlineAt) {
        if (!startAt.equals(currentStartAt)) {
            if (!startAt.isAfter(now)) {
                throw invalidSchedule("startAt", "START_IN_PAST");
            }
            if (startAt.isAfter(now.plus(MAX_START_AHEAD))) {
                throw invalidSchedule("startAt", "START_TOO_FAR");
            }
        }
        if (!endAt.isAfter(startAt)) {
            throw invalidSchedule("endAt", "END_BEFORE_START");
        }
        if (deadlineAt != null && deadlineAt.isAfter(startAt)) {
            throw invalidSchedule("deadlineAt", "DEADLINE_AFTER_START");
        }
    }

    /** 모집 연장 검사 (PRD v2 BR-87). 새 마감은 지금 마감과 현재보다 뒤이고 시작 시간 이전(같아도 된다)이어야 한다. */
    public static void validateExtension(Instant now, Instant startAt, Instant currentDeadlineAt, Instant deadlineAt) {
        if (!deadlineAt.isAfter(currentDeadlineAt) || !deadlineAt.isAfter(now)) {
            throw invalidSchedule("deadlineAt", "DEADLINE_NOT_LATER");
        }
        if (deadlineAt.isAfter(startAt)) {
            throw invalidSchedule("deadlineAt", "DEADLINE_AFTER_START");
        }
    }

    /** 정원은 작성자 포함 2~50명 (BR-01). */
    public static void validateCapacity(int capacity) {
        if (capacity < MIN_CAPACITY || capacity > MAX_CAPACITY) {
            throw new BusinessException(ErrorCode.INVALID_CAPACITY);
        }
    }

    /** 정원 변경은 2~50이면서 현재 확정 인원 이상이어야 한다 (BR-01, BR-06). */
    public static void validateCapacityChange(int capacity, int confirmedCount) {
        validateCapacity(capacity);
        if (capacity < confirmedCount) {
            throw new BusinessException(ErrorCode.CAPACITY_BELOW_CONFIRMED);
        }
    }

    /** 수준 범위와 나이 범위는 최소가 최대보다 클 수 없다. 한쪽만 있어도 된다 (BR-02). 출석률은 정한 값만 된다 (PRD v2 BR-69). */
    public static void validateConditions(PostConditions conditions, Sport sport) {
        // 기타 종목에는 OWN 등급이 없다 (PRD v2 BR-102, BR-106)
        if (sport == Sport.OTHER && conditions.levelBasis() == LevelBasis.OWN_LEVEL) {
            throw new BusinessException(ErrorCode.INVALID_CONDITION);
        }
        if (conditions.levelMin() != null && conditions.levelMax() != null
                && conditions.levelMin().compareTo(conditions.levelMax()) > 0) {
            throw new BusinessException(ErrorCode.INVALID_CONDITION);
        }
        Integer ageMin = conditions.ageMin();
        Integer ageMax = conditions.ageMax();
        if ((ageMin != null && ageMin < 0) || (ageMax != null && ageMax < 0)
                || (ageMin != null && ageMax != null && ageMin > ageMax)) {
            throw new BusinessException(ErrorCode.INVALID_CONDITION);
        }
        if (conditions.attendanceRateMin() != null
                && !ATTENDANCE_RATE_MINS.contains(conditions.attendanceRateMin())) {
            throw new BusinessException(ErrorCode.INVALID_CONDITION);
        }
    }

    /**
     * 사진은 최대 3장이고, 우리 버킷에 올린 주소만 받는다. 장수를 원소 검사보다 먼저 본다.
     * 원소마다 오류를 만들지 않고 첫 잘못된 주소 하나만 알려서, 큰 목록이 응답을 부풀리지 못하게 한다.
     *
     * @param requiredPrefix 이 작성자의 사진 주소가 시작해야 하는 문자열. null이면 받을 수 있는 주소가 없다
     */
    public static void validateImages(List<String> imageUrls, String requiredPrefix) {
        if (imageUrls.size() > MAX_IMAGES) {
            throw new BusinessException(ErrorCode.TOO_MANY_IMAGES);
        }
        for (String url : imageUrls) {
            if (url == null || url.isBlank() || url.length() > MAX_IMAGE_URL_LENGTH
                    || requiredPrefix == null || !url.startsWith(requiredPrefix)) {
                throw new BusinessException(ErrorCode.INVALID_REQUEST,
                        List.of(new Detail("imageUrls", "InvalidImageUrl")));
            }
        }
    }

    /**
     * 종목이 기타면 sportOther는 필수이고 2~20자다 (BR-18).
     *
     * @return 저장할 sportOther. 기타가 아니면 null (보내도 무시한다)
     */
    public static String validateSportOther(Sport sport, String sportOther) {
        if (sport != Sport.OTHER) {
            return null;
        }
        String trimmed = sportOther == null ? "" : sportOther.strip();
        if (trimmed.length() < SPORT_OTHER_MIN || trimmed.length() > SPORT_OTHER_MAX) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, List.of(new Detail("sportOther", "Size")));
        }
        return trimmed;
    }

    private static BusinessException invalidSchedule(String field, String reason) {
        return new BusinessException(ErrorCode.INVALID_SCHEDULE, List.of(new Detail(field, reason)));
    }
}
