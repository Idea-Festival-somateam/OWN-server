package com.example.own.user.dto;

import com.example.own.user.domain.Level;
import com.example.own.user.domain.PreferredTime;
import com.example.own.user.domain.Region;
import com.example.own.user.domain.Sport;
import jakarta.validation.GroupSequence;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 운동 선호 조건·활동 지역 저장 요청 (contracts/api/02-profile.md의 PUT /v1/me/preferences). 전체를 덮어쓴다.
 * 세 목록은 꼭 보내야 하고(빠지면 400), 빈 배열이면 그 목록을 비운다 (2026-12-21 결정).
 * 여기서는 형식만 보고, 중복과 sportOther 규칙은 PreferencesService가 본다.
 * <p>
 * 검사는 두 단계다. 먼저 목록이 있는지와 길이를 보고, 통과했을 때만 목록 안의 칸(null)을 본다.
 * Bean Validation은 길이 검사가 실패해도 칸 검사를 멈추지 않아서, 한 단계로 두면 아주 긴 목록이 칸마다 details를
 * 한 줄씩 만든다. 지역은 3개까지다(BR-17). 선호 시간은 같은 값을 두 번 넣을 수 없어서 값의 개수(8)를 넘으면 반드시 틀린 요청이다.
 *
 * @param regions        활동 지역. 시·군·구 코드, 3개까지 (PRD BR-17)
 * @param sports         관심 종목과 종목별 운동 수준 (PRD BR-18, BR-19). 5개까지
 * @param preferredTimes 선호 시간 조합 (PRD BR-19a)
 */
@GroupSequence({UpdatePreferencesRequest.class, UpdatePreferencesRequest.Elements.class})
public record UpdatePreferencesRequest(
        @NotNull @Size(max = REGION_MAX_COUNT)
        List<@NotNull(groups = Elements.class) Region> regions,

        @NotNull @Size(max = SPORT_MAX_COUNT)
        List<@NotNull(groups = Elements.class) SportItem> sports,

        @NotNull @Size(max = PREFERRED_TIME_COUNT)
        List<@NotNull(groups = Elements.class) PreferredTime> preferredTimes) {

    /** 활동 지역 최대 개수. 전국 시·군·구 중에서 고른다 (BR-17, 2026-12-23 결정) */
    static final int REGION_MAX_COUNT = 3;
    /** 선호 시간 조합 8가지 (PreferredTime 값 개수) */
    static final int PREFERRED_TIME_COUNT = 8;
    /** 관심 종목 최대 개수. 기타 종목을 이름만 바꿔 끝없이 넣지 못하게 한다 (2026-12-21 결정, own-docs 계약에 아직 없음) */
    static final int SPORT_MAX_COUNT = 5;

    /** 두 번째 검사 단계: 목록 안의 칸 */
    public interface Elements {
    }

    /**
     * 관심 종목 하나. sport와 level이 빠졌는지는 PreferencesService가 본다 (details reason은 NotNull).
     * 여기에 Bean Validation을 붙이면 길이 검사가 실패해도 칸마다 검사가 돌아서 두 단계 검사가 깨진다.
     *
     * @param sport      필수
     * @param sportOther sport가 OTHER일 때만 보낸다 (2~20자, 앞뒤 공백은 빼고 센다)
     * @param level      필수
     */
    public record SportItem(Sport sport, String sportOther, Level level) {
    }
}
