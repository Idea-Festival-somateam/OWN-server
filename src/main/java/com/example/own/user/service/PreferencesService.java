package com.example.own.user.service;

import com.example.own.global.error.BusinessException;
import com.example.own.global.error.ErrorCode;
import com.example.own.global.error.ErrorResponse;
import com.example.own.user.domain.Sport;
import com.example.own.user.domain.SportPreference;
import com.example.own.user.domain.User;
import com.example.own.user.dto.MeResponse;
import com.example.own.user.dto.UpdatePreferencesRequest;
import com.example.own.user.dto.UpdatePreferencesRequest.SportItem;
import com.example.own.user.repository.UserRepository;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 운동 선호 조건·활동 지역 저장 (PRD FR-PROF-03, FR-PROF-04, BR-17~19a,
 * contracts/api/02-profile.md의 PUT /v1/me/preferences). 본인 것만 전체를 덮어쓴다.
 * <p>
 * 계약에 없던 부분은 2026-12-21에 정했다.
 * <ul>
 *   <li>세 목록 모두 빈 배열을 받는다. 지역이나 종목을 비우면 onboardingCompleted가 다시 false가 된다.</li>
 *   <li>활동 지역·선호 시간에 같은 값이 두 번 있으면 400이다.</li>
 *   <li>기타(OTHER) 종목은 이름이 다르면 여러 개 넣을 수 있다. 앞뒤 공백과 영문 대소문자는 무시하고 비교한다.</li>
 *   <li>OTHER가 아닌 종목에 sportOther를 보내면 400이다.</li>
 *   <li>관심 종목은 5개까지다 (UpdatePreferencesRequest의 @Size).</li>
 * </ul>
 * 실패는 모두 INVALID_REQUEST이고, details에 어느 칸이 왜 틀렸는지 넣는다.
 */
@Service
public class PreferencesService {

    static final String DUPLICATED = "DUPLICATED";
    static final String REQUIRED = "REQUIRED";
    static final String NOT_ALLOWED = "NOT_ALLOWED";
    /** Bean Validation의 길이 오류와 같은 이름 */
    static final String SIZE = "Size";
    /** Bean Validation의 필수값 오류와 같은 이름 */
    static final String NOT_NULL = "NotNull";

    private static final int SPORT_OTHER_MIN_LENGTH = 2;

    private final UserRepository userRepository;
    private final MeService meService;

    public PreferencesService(UserRepository userRepository, MeService meService) {
        this.userRepository = userRepository;
        this.meService = meService;
    }

    /**
     * @param userId Access 토큰의 사용자 ID
     * @return 저장한 뒤의 내 정보 (GET /v1/me와 같은 모양)
     * @throws BusinessException INVALID_REQUEST: 중복, sportOther 규칙 위반,
     *                           USER_NOT_FOUND: 토큰은 맞지만 그 회원이 DB에 없을 때
     */
    @Transactional
    public MeResponse updatePreferences(long userId, UpdatePreferencesRequest request) {
        List<ErrorResponse.Detail> errors = new ArrayList<>();
        addDuplicates(errors, "regions", request.regions());
        addDuplicates(errors, "preferredTimes", request.preferredTimes());
        List<SportPreference> sports = toSports(request.sports(), errors);
        if (!errors.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, errors);
        }

        // 같은 회원이 동시에 저장하면 두 요청이 같은 옛 목록을 보고 각자 바뀐 칸만 고쳐서 목록이 섞이거나
        // display_order에 빈 번호가 생긴다. 회원 행을 잠가 한 번에 하나씩 덮어쓰게 한다.
        User user = userRepository.findByIdForUpdate(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        user.replacePreferences(request.regions(), sports, request.preferredTimes());
        userRepository.flush();
        return meService.getMe(userId);
    }

    /** 앞에 나온 값과 같은 값마다 그 칸을 details에 넣는다. 예: regions[2] DUPLICATED */
    private static void addDuplicates(List<ErrorResponse.Detail> errors, String field, List<?> values) {
        Set<Object> seen = new HashSet<>();
        for (int i = 0; i < values.size(); i++) {
            if (!seen.add(values.get(i))) {
                errors.add(new ErrorResponse.Detail(field + "[" + i + "]", DUPLICATED));
            }
        }
    }

    /** 종목 규칙(BR-18, BR-19)을 확인하며 저장할 값으로 바꾼다. 틀린 칸은 errors에 넣는다. */
    private static List<SportPreference> toSports(List<SportItem> items, List<ErrorResponse.Detail> errors) {
        List<SportPreference> sports = new ArrayList<>();
        Set<Sport> seenSports = new HashSet<>();
        Set<String> seenOtherNames = new HashSet<>();
        for (int i = 0; i < items.size(); i++) {
            SportItem item = items.get(i);
            String field = "sports[" + i + "]";
            // 빠진 칸은 길이 검사(최대 5개)를 통과한 뒤에만 여기서 본다 (UpdatePreferencesRequest 참고)
            if (item.level() == null) {
                errors.add(new ErrorResponse.Detail(field + ".level", NOT_NULL));
            }
            if (item.sport() == null) {
                errors.add(new ErrorResponse.Detail(field + ".sport", NOT_NULL));
                continue;
            }
            if (item.sport() != Sport.OTHER) {
                if (item.sportOther() != null) {
                    errors.add(new ErrorResponse.Detail(field + ".sportOther", NOT_ALLOWED));
                }
                if (!seenSports.add(item.sport())) {
                    errors.add(new ErrorResponse.Detail(field + ".sport", DUPLICATED));
                }
                sports.add(new SportPreference(item.sport(), null, item.level()));
                continue;
            }

            String name = item.sportOther() == null ? "" : item.sportOther().strip();
            if (item.sportOther() == null || name.isEmpty()) {
                errors.add(new ErrorResponse.Detail(field + ".sportOther", REQUIRED));
            } else if (name.length() < SPORT_OTHER_MIN_LENGTH || name.length() > SportPreference.SPORT_OTHER_MAX_LENGTH) {
                // 글자 수는 다른 입력과 같이 UTF-16 길이로 센다
                errors.add(new ErrorResponse.Detail(field + ".sportOther", SIZE));
            } else if (!seenOtherNames.add(lowerAscii(name))) {
                errors.add(new ErrorResponse.Detail(field + ".sportOther", DUPLICATED));
            }
            sports.add(new SportPreference(Sport.OTHER, name, item.level()));
        }
        return sports;
    }

    /** 영문 A~Z만 소문자로 바꾼다. 다른 글자(전각 영문, 그리스·키릴 문자 등)의 대소문자는 다른 이름으로 본다. */
    static String lowerAscii(String name) {
        StringBuilder sb = new StringBuilder(name.length());
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            sb.append(c >= 'A' && c <= 'Z' ? (char) (c + ('a' - 'A')) : c);
        }
        return sb.toString();
    }
}
