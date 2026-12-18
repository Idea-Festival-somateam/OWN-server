package com.example.own.global.error;

import java.util.List;

/**
 * 비즈니스 규칙 위반을 알리는 예외. 서비스 코드에서 던지면 GlobalExceptionHandler가
 * ErrorCode의 HTTP 상태와 공통 에러 형식으로 바꿔 응답한다.
 * 예: throw new BusinessException(ErrorCode.CAPACITY_FULL);
 */
public class BusinessException extends RuntimeException {

    private final ErrorCode errorCode;
    private final List<ErrorResponse.Detail> details;

    public BusinessException(ErrorCode errorCode) {
        this(errorCode, List.of());
    }

    public BusinessException(ErrorCode errorCode, List<ErrorResponse.Detail> details) {
        super(errorCode.name());
        this.errorCode = errorCode;
        this.details = List.copyOf(details);
    }

    public ErrorCode errorCode() {
        return errorCode;
    }

    public List<ErrorResponse.Detail> details() {
        return details;
    }
}
