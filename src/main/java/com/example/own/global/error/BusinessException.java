package com.example.own.global.error;

import java.util.List;

/**
 * 비즈니스 규칙 위반을 알리는 예외. 서비스 코드에서 던지면 GlobalExceptionHandler가
 * ErrorCode의 HTTP 상태와 공통 에러 형식으로 바꿔 응답한다.
 * 예: throw new BusinessException(ErrorCode.CAPACITY_FULL);
 */
public class BusinessException extends RuntimeException {

    private final ErrorCode errorCode;
    private final String userMessage;
    private final List<ErrorResponse.Detail> details;

    public BusinessException(ErrorCode errorCode) {
        this(errorCode, List.of());
    }

    public BusinessException(ErrorCode errorCode, List<ErrorResponse.Detail> details) {
        this(errorCode, errorCode.message(), details);
    }

    /** 계약의 안내 문구에 바뀌는 값이 들어갈 때만 쓴다. 예: CODE_INVALID의 남은 횟수 */
    public BusinessException(ErrorCode errorCode, String userMessage, List<ErrorResponse.Detail> details) {
        super(errorCode.name());
        this.errorCode = errorCode;
        this.userMessage = userMessage;
        this.details = List.copyOf(details);
    }

    public ErrorCode errorCode() {
        return errorCode;
    }

    /** 앱이 화면에 그대로 보여주는 문구 */
    public String userMessage() {
        return userMessage;
    }

    public List<ErrorResponse.Detail> details() {
        return details;
    }
}
