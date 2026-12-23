package com.example.own.club.domain;

import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.global.error.ErrorResponse.Detail;
import com.example.own.user.domain.Sport;
import java.util.List;
import java.util.regex.Pattern;

/** 클럽 정보 규칙 검증 (PRD v2 BR-31, BR-33, BR-34, contracts/api/09-club.md). */
public final class ClubPolicy {

    public static final int MIN_CAPACITY = 2;
    public static final int MAX_CAPACITY = 100;
    public static final int DESCRIPTION_MAX_LENGTH = 150;
    public static final int MAX_IMAGE_URL_LENGTH = 500;
    public static final int SPORT_OTHER_MIN = 2;
    public static final int SPORT_OTHER_MAX = 20;

    /** 사진 주소에서 사용자 ID 뒤에 올 수 있는 글자. '/'를 막아서 "7_/../8_..."처럼 남의 사진을 가리키지 못하게 한다. */
    private static final Pattern IMAGE_FILE_NAME = Pattern.compile("[0-9A-Za-z_.]+");

    private ClubPolicy() {
    }

    /** @return 저장할 이름 (앞뒤 띄어쓰기를 지운 값) */
    public static String validateName(String name) {
        String trimmed = ClubNames.trim(name);
        if (!ClubNames.isValid(trimmed)) {
            throw invalid("name", "Pattern");
        }
        return trimmed;
    }

    /** 정원은 클럽장을 포함해 2~100명 (BR-33). */
    public static void validateCapacity(int capacity) {
        if (capacity < MIN_CAPACITY || capacity > MAX_CAPACITY) {
            throw new BusinessException(ErrorCode.INVALID_CLUB_CAPACITY);
        }
    }

    /** 정원을 바꿀 때는 2~100이면서 현재 인원 이상이어야 한다 (BR-33). */
    public static void validateCapacityChange(int capacity, int memberCount) {
        validateCapacity(capacity);
        if (capacity < memberCount) {
            throw new BusinessException(ErrorCode.CLUB_CAPACITY_BELOW_MEMBERS);
        }
    }

    /**
     * 종목이 기타면 sportOther는 필수이고 2~20자다 (BR-31, PRD BR-18).
     *
     * @return 저장할 sportOther. 기타가 아니면 null (보내도 무시한다. 모집글과 같다)
     */
    public static String validateSportOther(Sport sport, String sportOther) {
        if (sport != Sport.OTHER) {
            return null;
        }
        String trimmed = sportOther == null ? "" : sportOther.strip();
        if (trimmed.length() < SPORT_OTHER_MIN || trimmed.length() > SPORT_OTHER_MAX) {
            throw invalid("sportOther", "Size");
        }
        return trimmed;
    }

    /**
     * 사진은 본인이 클럽 사진으로 올린 주소만 받는다.
     *
     * @param requiredPrefix 이 사용자의 사진 주소가 시작해야 하는 문자열. null이면 받을 수 있는 주소가 없다
     */
    public static void validateImageUrl(String imageUrl, String requiredPrefix) {
        if (requiredPrefix == null || imageUrl.length() > MAX_IMAGE_URL_LENGTH
                || !imageUrl.startsWith(requiredPrefix)
                || !IMAGE_FILE_NAME.matcher(imageUrl.substring(requiredPrefix.length())).matches()) {
            throw invalid("imageUrl", "InvalidImageUrl");
        }
    }

    private static BusinessException invalid(String field, String reason) {
        return new BusinessException(ErrorCode.INVALID_REQUEST, List.of(new Detail(field, reason)));
    }
}
