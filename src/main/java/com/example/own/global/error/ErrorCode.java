package com.example.own.global.error;

/**
 * 에러 코드 목록. docs/contracts/api/08-error-codes.md 와 같아야 한다.
 * 계약을 바꿀 때는 docs 레포를 먼저 고치고 이 파일을 맞춘다.
 * 채팅 관련 코드는 Nest 서버가 쓰므로 여기에는 없다.
 */
public enum ErrorCode {

    // 공통
    INVALID_REQUEST(400, "입력한 내용을 다시 확인해 주세요."), // 입력값 형식·길이·필수값 오류
    UNAUTHORIZED(401, "다시 로그인해 주세요."), // 토큰이 없거나 잘못됨
    TOKEN_EXPIRED(401, ""), // Access 토큰 만료. 앱이 재발급 후 다시 요청
    FORBIDDEN(403, "권한이 없어요."), // 권한 없음
    RATE_LIMITED(429, "잠시 후 다시 시도해 주세요."), // 요청이 너무 많음
    INTERNAL_ERROR(500, "일시적인 오류가 생겼어요. 잠시 후 다시 시도해 주세요."), // 서버 오류

    // 회원·인증
    EMAIL_ALREADY_REGISTERED(409, "이미 가입된 이메일이에요."), // 이미 가입된 이메일
    CODE_RESEND_TOO_SOON(429, "1분 뒤에 다시 받을 수 있어요."), // 1분 안에 재발송
    CODE_INVALID(400, "인증코드가 맞지 않아요."), // 인증코드 불일치
    CODE_EXPIRED(400, "인증코드가 만료됐어요. 새 코드를 받아 주세요."), // 5분 지남
    CODE_ATTEMPTS_EXCEEDED(400, "5번 틀려서 새 코드를 받아야 해요."), // 5번 틀림
    EMAIL_NOT_VERIFIED(400, "이메일 인증을 먼저 해 주세요."), // 인증 없이 가입 시도
    NICKNAME_DUPLICATED(409, "이미 쓰고 있는 닉네임이에요."), // 닉네임 중복
    PASSWORD_POLICY_VIOLATION(400, "비밀번호는 8~16자로 영문, 숫자, 특수문자를 모두 넣어 주세요."), // 비밀번호 규칙 위반
    UNDER_AGE(400, "만 14세 이상만 가입할 수 있어요."), // 만 14세 미만
    REQUIRED_TERMS_NOT_AGREED(400, "필수 약관에 동의해 주세요."), // 필수 약관 미동의
    LOGIN_FAILED(401, "이메일 또는 비밀번호가 맞지 않아요."), // 이메일·비밀번호 불일치
    REFRESH_TOKEN_INVALID(401, "다시 로그인해 주세요."), // 잘못되거나 로그아웃된 Refresh 토큰
    REFRESH_TOKEN_EXPIRED(401, "다시 로그인해 주세요."), // Refresh 토큰 만료

    // 프로필
    USER_NOT_FOUND(404, "사용자를 찾을 수 없어요."), // 없거나 탈퇴한 사용자
    FILE_TOO_LARGE(413, "5MB 이하 사진만 올릴 수 있어요."), // 사진 5MB 초과
    UNSUPPORTED_FILE_TYPE(415, "jpg, png 사진만 올릴 수 있어요."), // jpg·png 아님
    CANNOT_FOLLOW_SELF(400, "자기 자신은 팔로우할 수 없어요."), // 자기 자신을 팔로우
    CANNOT_BLOCK_SELF(400, "자기 자신은 차단할 수 없어요."), // 자기 자신을 차단
    BLOCKED_USER(403, "이 사용자와는 할 수 없는 동작이에요."), // 차단 관계라 팔로우·메시지 요청·참가 불가

    // 모집글
    POST_NOT_FOUND(404, "삭제됐거나 없는 모집글이에요."), // 없거나 삭제된 글
    NOT_POST_AUTHOR(403, "작성자만 할 수 있어요."), // 작성자가 아님
    INVALID_SCHEDULE(400, "일정을 다시 확인해 주세요."), // 시간 규칙 위반. details의 reason: START_IN_PAST, START_TOO_FAR, END_BEFORE_START, DEADLINE_AFTER_START
    INVALID_CAPACITY(400, "정원은 2~50명으로 정해 주세요."), // 정원 2~50 밖
    INVALID_CONDITION(400, "참가 조건을 다시 확인해 주세요."), // 참가 조건 범위 오류
    CAPACITY_BELOW_CONFIRMED(409, "지금 참가한 인원보다 적게 줄일 수 없어요."), // 확정 인원보다 적게 줄임
    POST_NOT_EDITABLE(409, "종료되거나 취소된 모집글은 바꿀 수 없어요."), // 종료·취소된 글 수정
    REOPEN_DECISION_REQUIRED(409, ""), // 일정 변경 시 재모집 여부 필요
    POST_HAS_PARTICIPANTS(409, "참가자가 있어서 삭제 대신 모집 취소를 해야 해요."), // 참가자 있는데 삭제
    POST_HAS_NO_PARTICIPANTS(409, "참가자가 없으면 삭제할 수 있어요."), // 참가자 없는데 모집 취소
    POST_ALREADY_STARTED(409, "이미 시작한 모임은 취소할 수 없어요."), // 시작 후 삭제·취소
    TOO_MANY_IMAGES(400, "사진은 3장까지 올릴 수 있어요."), // 모집글 사진 4장 이상

    // 참가
    POST_NOT_OPEN(409, "지금은 신청을 받지 않는 모임이에요."), // 모집 중이 아님
    DEADLINE_PASSED(409, "신청이 마감됐어요."), // 마감 시간 지남
    OWN_POST(409, "내가 만든 모임이에요."), // 내 글에 신청
    CONDITION_NOT_MET(403, "참가 조건에 맞지 않아요."), // 참가 조건 미충족. details의 field: level, gender, age
    LEVEL_NOT_SET(409, "이 종목의 운동 수준을 먼저 설정해 주세요."), // 이 종목의 수준을 설정 안 함. 앱이 수준을 입력받아 저장한 뒤 다시 신청
    CAPACITY_FULL(409, "정원이 다 찼어요."), // 정원 참
    NOT_PARTICIPATING(404, "참가하지 않은 모임이에요."), // 참가하지 않은 모임 취소
    CANCEL_DEADLINE_PASSED(409, "마감 시간이 지나 취소할 수 없어요."), // 마감 후 참가 취소

    // 추천·AI
    MESSAGE_TOO_LONG(400, "글자 수를 줄여 주세요."), // AI 500자, 채팅·메시지 요청 1000자 초과
    AI_TIMEOUT(504, "AI 추천이 늦어지고 있어요. 잠시 후 다시 시도해 주세요."), // Claude 응답 지연
    AI_UNAVAILABLE(503, "지금은 AI 추천을 쓸 수 없어요. 잠시 후 다시 시도해 주세요."), // Claude 장애, 빈 응답, 형식 오류

    // 알림
    NOTIFICATION_NOT_FOUND(404, "알림을 찾을 수 없어요."), // 없거나 남의 알림
    REQUIRED_NOTIFICATION(400, "필수 알림은 끌 수 없어요."); // 필수 알림 끄기

    private final int status;
    private final String message;

    ErrorCode(int status, String message) {
        this.status = status;
        this.message = message;
    }

    public int status() {
        return status;
    }

    /** 앱이 화면에 그대로 보여주는 문구. 빈 문자열이면 앱이 보여주지 않는 코드다 (예: TOKEN_EXPIRED). */
    public String message() {
        return message;
    }
}
