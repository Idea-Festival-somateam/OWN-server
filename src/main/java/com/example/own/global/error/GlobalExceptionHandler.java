package com.example.own.global.error;

import java.util.List;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.method.ParameterErrors;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;

/**
 * 모든 실패 응답을 공통 에러 형식으로 바꾼다.
 * 내부 예외 메시지나 개인정보는 응답에 넣지 않고 로그에만 남긴다 (PRD 10.4).
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ErrorResponse> handleBusiness(BusinessException e) {
        ErrorCode code = e.errorCode();
        return ResponseEntity.status(code.status())
                .body(new ErrorResponse(code.name(), e.userMessage(), e.details()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException e) {
        List<ErrorResponse.Detail> details = e.getBindingResult().getFieldErrors().stream()
                .map(fe -> new ErrorResponse.Detail(fe.getField(), fe.getCode()))
                .toList();
        return badRequest(details);
    }

    /** 쿼리·경로 파라미터에 붙인 검증(@Pattern, @Max 등)이 실패했을 때. 본문 검증과 같은 모양으로 응답한다. */
    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ErrorResponse> handleParameterValidation(HandlerMethodValidationException e) {
        List<ErrorResponse.Detail> details = e.getParameterValidationResults().stream()
                .flatMap(GlobalExceptionHandler::toDetails)
                .toList();
        return badRequest(details);
    }

    @ExceptionHandler({
            HttpMessageNotReadableException.class,
            MissingServletRequestParameterException.class,
            MethodArgumentTypeMismatchException.class
    })
    public ResponseEntity<ErrorResponse> handleBadRequest(Exception e) {
        return badRequest(List.of());
    }

    /** 사진이 spring.servlet.multipart 크기 제한(5MB)을 넘었을 때. 컨트롤러에 오기 전에 걸린다. */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ErrorResponse> handleUploadTooLarge(MaxUploadSizeExceededException e) {
        ErrorCode code = ErrorCode.FILE_TOO_LARGE;
        return ResponseEntity.status(code.status()).body(ErrorResponse.of(code));
    }

    /** 사진 API에 multipart가 아닌 요청을 보냈거나 multipart 본문이 깨졌을 때 */
    @ExceptionHandler(MultipartException.class)
    public ResponseEntity<ErrorResponse> handleBadMultipart(MultipartException e) {
        return badRequest(List.of());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpected(Exception e) {
        // 없는 경로(404), 지원하지 않는 메서드(405) 같은 스프링 기본 오류는 원래 상태 코드를 그대로 쓴다.
        // 계약에 전용 코드가 없어서 본문은 INVALID_REQUEST로 준다. 전용 코드가 필요하면 docs의 에러 코드에 먼저 추가한다.
        if (e instanceof org.springframework.web.ErrorResponse springError
                && springError.getStatusCode().is4xxClientError()) {
            return ResponseEntity.status(springError.getStatusCode()).body(ErrorResponse.of(ErrorCode.INVALID_REQUEST));
        }
        log.error("처리하지 못한 예외", e);
        ErrorCode code = ErrorCode.INTERNAL_ERROR;
        return ResponseEntity.status(code.status()).body(ErrorResponse.of(code));
    }

    private static Stream<ErrorResponse.Detail> toDetails(ParameterValidationResult result) {
        if (result instanceof ParameterErrors body) {
            return body.getFieldErrors().stream()
                    .map(fe -> new ErrorResponse.Detail(fe.getField(), fe.getCode()));
        }
        String parameter = result.getMethodParameter().getParameterName();
        return result.getResolvableErrors().stream()
                .map(error -> {
                    // 코드 목록의 마지막이 제약 이름이다 (예: Pattern)
                    String[] codes = error.getCodes();
                    return new ErrorResponse.Detail(parameter,
                            codes == null || codes.length == 0 ? null : codes[codes.length - 1]);
                });
    }

    private ResponseEntity<ErrorResponse> badRequest(List<ErrorResponse.Detail> details) {
        ErrorCode code = ErrorCode.INVALID_REQUEST;
        return ResponseEntity.status(code.status()).body(ErrorResponse.of(code, details));
    }
}
