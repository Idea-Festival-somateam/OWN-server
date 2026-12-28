package com.example.own.post.dto;

import com.example.own.post.domain.JoinScope;
import com.example.own.post.domain.LevelBasis;
import com.example.own.post.domain.PostConditions;
import com.example.own.user.domain.Gender;
import com.example.own.user.domain.Level;
import com.example.own.user.domain.Region;
import com.example.own.user.domain.Sport;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * POST /v1/posts 요청 (contracts/api/03-posts.md). 형식·길이는 여기서, 업무 규칙(시간·정원·조건·사진 수)은 PostPolicy에서 검증한다.
 * 작성자는 요청에 없다. 인증 토큰에서 꺼낸다.
 */
public record PostCreateRequest(
        @NotBlank @Size(max = 40) String title,
        @NotNull Sport sport,
        String sportOther,
        @NotNull Region region,
        @NotBlank @Size(max = 100) String place,
        @NotNull OffsetDateTime startAt,
        @NotNull OffsetDateTime endAt,
        OffsetDateTime deadlineAt,
        @NotNull Integer capacity,
        @Valid Conditions conditions,
        List<String> imageUrls,
        @NotBlank @Size(max = 1000) String description,
        Long clubId,
        JoinScope joinScope,
        @DecimalMin("-90") @DecimalMax("90") Double latitude,
        @DecimalMin("-180") @DecimalMax("180") Double longitude) {

    /** 좌표 없이 만든다. */
    public PostCreateRequest(String title, Sport sport, String sportOther, Region region, String place,
                             OffsetDateTime startAt, OffsetDateTime endAt, OffsetDateTime deadlineAt, Integer capacity,
                             Conditions conditions, List<String> imageUrls, String description, Long clubId,
                             JoinScope joinScope) {
        this(title, sport, sportOther, region, place, startAt, endAt, deadlineAt, capacity, conditions, imageUrls,
                description, clubId, joinScope, null, null);
    }

    /** 값이 null이면 그 조건은 없다. */
    public record Conditions(Level levelMin, Level levelMax, Gender gender, Integer ageMin, Integer ageMax,
                             LevelBasis levelBasis, Integer attendanceRateMin) {

        public PostConditions toDomain() {
            return new PostConditions(levelMin, levelMax, gender, ageMin, ageMax, levelBasis, attendanceRateMin);
        }
    }

    public PostConditions conditionsOrNone() {
        return conditions == null ? PostConditions.NONE : conditions.toDomain();
    }

    public List<String> imageUrlsOrEmpty() {
        return imageUrls == null ? List.of() : imageUrls;
    }
}
