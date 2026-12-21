package com.example.own.global.error;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/**
 * 실패 응답 형식. docs/contracts/api/08-error-codes.md 의 '에러 응답 형식'과 같다.
 * 예: { "code": "CAPACITY_FULL", "message": "정원이 다 찼어요.", "details": [] }
 */
public record ErrorResponse(String code, String message, List<Detail> details) {

    /**
     * 입력값 오류일 때 필드별 이유. 예: { "field": "nickname", "reason": "DUPLICATED" }
     *
     * @param remainingAttempts CODE_INVALID의 남은 횟수. 다른 에러에서는 null이고 응답에 넣지 않는다
     */
    public record Detail(String field, String reason,
                         @JsonInclude(JsonInclude.Include.NON_NULL) Integer remainingAttempts) {

        public Detail(String field, String reason) {
            this(field, reason, null);
        }
    }

    public static ErrorResponse of(ErrorCode errorCode) {
        return new ErrorResponse(errorCode.name(), errorCode.message(), List.of());
    }

    public static ErrorResponse of(ErrorCode errorCode, List<Detail> details) {
        return new ErrorResponse(errorCode.name(), errorCode.message(), List.copyOf(details));
    }
}
