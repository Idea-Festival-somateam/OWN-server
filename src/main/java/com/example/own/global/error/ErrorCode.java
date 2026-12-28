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
    NICKNAME_DUPLICATED(409, "이미 쓰고 있는 닉네임이에요."), // 닉네임 중복
    PASSWORD_POLICY_VIOLATION(400, "비밀번호는 8~16자로 영문, 숫자, 특수문자를 모두 넣어 주세요."), // 비밀번호 규칙 위반
    LOGIN_FAILED(401, "닉네임 또는 비밀번호가 맞지 않아요."), // 닉네임·비밀번호 불일치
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
    INVALID_SCHEDULE(400, "일정을 다시 확인해 주세요."), // 시간 규칙 위반. details의 reason: START_IN_PAST, START_TOO_FAR, END_BEFORE_START, DEADLINE_AFTER_START, DEADLINE_NOT_LATER (모집 연장)
    INVALID_CAPACITY(400, "정원은 2~50명으로 정해 주세요."), // 정원 2~50 밖
    INVALID_CONDITION(400, "참가 조건을 다시 확인해 주세요."), // 참가 조건 범위 오류
    CAPACITY_BELOW_CONFIRMED(409, "지금 참가한 인원보다 적게 줄일 수 없어요."), // 확정 인원보다 적게 줄임
    POST_NOT_EDITABLE(409, "종료되거나 취소된 모집글은 바꿀 수 없어요."), // 종료·취소된 글 수정
    REOPEN_DECISION_REQUIRED(409, ""), // 일정 변경 시 재모집 여부 필요
    POST_HAS_PARTICIPANTS(409, "참가자가 있어서 삭제 대신 모집 취소를 해야 해요."), // 참가자 있는데 삭제
    POST_HAS_NO_PARTICIPANTS(409, "참가자가 없으면 삭제할 수 있어요."), // 참가자 없는데 모집 취소
    DEADLINE_NOT_EXTENDABLE(409, "마감 시간을 미룰 수 없는 모임이에요."), // 마감 시간을 정하지 않음, 정원이 참, 시작·종료·취소됨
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

    // 클럽
    CLUB_NOT_FOUND(404, "없어졌거나 찾을 수 없는 클럽이에요."), // 없거나 해체된 클럽
    CLUB_NAME_DUPLICATED(409, "이미 있는 클럽 이름이에요."), // 클럽 이름 중복
    INVALID_CLUB_CAPACITY(400, "클럽 정원은 2~100명으로 정해 주세요."), // 클럽 정원 2~100 밖
    CLUB_CAPACITY_BELOW_MEMBERS(409, "지금 인원보다 적게 줄일 수 없어요."), // 현재 인원보다 적게 줄임
    NOT_CLUB_MEMBER(403, "클럽 멤버만 할 수 있어요."), // 클럽 멤버가 아님
    NOT_CLUB_STAFF(403, "클럽장과 운영진만 할 수 있어요."), // 클럽장·운영진이 아님
    NOT_CLUB_LEADER(403, "클럽장만 할 수 있어요."), // 클럽장이 아님. 운영진이 운영진을 강퇴할 때도
    CLUB_FULL(409, "클럽 정원이 다 찼어요."), // 클럽 정원 참 (바로 가입, 가입 승인)
    CLUB_KICKED(403, "강퇴된 클럽이라 가입하거나 참가할 수 없어요."), // 강퇴된 클럽에 가입, 그 클럽 모집글에 참가
    CLUB_LEADER_CANNOT_LEAVE(409, "클럽장을 넘기거나 클럽을 해체해야 나갈 수 있어요."), // 클럽장이 나가려 함
    CANNOT_TARGET_LEADER(400, "클럽장에게는 할 수 없는 동작이에요."), // 클럽장을 강퇴하거나 역할을 바꾸려 함
    CLUB_MEMBER_NOT_FOUND(404, "클럽에 없는 멤버예요."), // 대상이 클럽 멤버가 아님
    CLUB_JOIN_REQUEST_NOT_FOUND(404, "가입 신청을 찾을 수 없어요."), // 없는 가입 신청, 취소할 신청이 없음
    CLUB_JOIN_REQUEST_NOT_PENDING(409, "이미 처리된 가입 신청이에요."), // 이미 처리·만료·취소된 신청

    CLUB_MEMBERS_ONLY(403, "클럽 멤버만 참가할 수 있는 모임이에요."), // 멤버만 모집글에 그 클럽이나 연합 클럽의 멤버가 아닌 사람이 신청
    CLUB_SPORT_MISMATCH(400, "클럽 종목으로만 모집글을 쓸 수 있어요."), // 클럽 모집글의 종목이 클럽과 다름
    CLUB_HAS_ACTIVE_POSTS(409, "끝나지 않은 클럽 모집글이 있어서 해체할 수 없어요."), // 모집 중·모집 완료 글이 있는데 해체
    CLUB_HAS_OPEN_RECORDS(409, "출석이나 평가가 끝나지 않은 모임이 있어서 해체할 수 없어요."), // 출석 기록 기한이나 평가 기한이 남은 모임이 있는데 해체

    // 연합
    CANNOT_ALLY_SELF(400, "자기 클럽과는 연합할 수 없어요."), // 자기 클럽에 연합 요청
    ALREADY_ALLIED(409, "이미 연합한 클럽이에요."), // 이미 연합한 클럽에 요청
    ALLIANCE_REQUEST_ALREADY_PENDING(409, "이미 대기 중인 연합 요청이 있어요."), // 두 클럽 사이에 대기 중인 요청이 있음 (상대가 보낸 것 포함)
    ALLIANCE_REQUEST_NOT_FOUND(404, "연합 요청을 찾을 수 없어요."), // 없거나 받은 요청이 아님
    ALLIANCE_REQUEST_NOT_PENDING(409, "이미 처리된 연합 요청이에요."), // 이미 처리됐거나 만료된 요청
    ALLIANCE_NOT_FOUND(404, "연합을 찾을 수 없어요."), // 없거나 풀린 연합

    // 출석·활약 평가
    NO_GAME_RECORD(409, "기록을 남기지 않는 모임이에요."), // 개인 모집글이나 모집 취소된 글
    NOT_ATTENDANCE_RECORDER(403, "출석을 고칠 권한이 없어요."), // 출석 기록 담당이 아님
    POST_NOT_ENDED(409, "모임이 끝난 뒤에 기록할 수 있어요."), // 모임이 끝나기 전에 출석 기록
    ATTENDANCE_DEADLINE_PASSED(409, "출석을 기록할 수 있는 기한이 지났어요."), // 모임 종료 48시간 뒤에 출석 기록, 대리인 지정·해제
    LEADER_IS_PARTICIPANT(409, "클럽장이 참가한 모임에는 대리인을 정할 수 없어요."), // 클럽장이 참가한 모임에 대리인 지정
    INVALID_DEPUTY(400, "이 모임에 참가하는 클럽 멤버만 대리인이 될 수 있어요."), // 대리인이 경기 참가자이면서 클럽 멤버인 사람이 아님

    // QR 출석
    QR_NOT_AVAILABLE(409, "지금은 QR 출석을 할 수 없어요."), // 시작 30분 전부터 종료까지가 아님, 취소된 글
    QR_TOO_FAR(409, "모임 장소에서 300m 안에 있어야 QR을 만들 수 있어요."), // 방장이 장소에서 300m 밖
    INVALID_QR(400, "이 모임의 출석 QR이 아니에요."), // 틀린 QR, 아직 만들지 않은 QR
    ATTENDANCE_QR_NOT_OPENED(409, "QR 출석을 하지 않은 모임은 출석을 기록할 수 없어요."), // QR 없이 출석 수정
    HOST_ABSENT_NOT_AVAILABLE(409, "지금은 방장이 안 왔다고 알릴 수 없어요."), // 시작 15분 전, QR이 있음, 기한 지남
    HOST_ABSENT_CONFIRMED(409, "방장이 오지 않은 것으로 처리된 모임이에요."), // 처리된 뒤에 QR 만들기

    NOT_ATTENDED(403, "이 모임에 출석한 사람만 할 수 있어요."), // 출석하지 않은 사람이 평가·투표
    REVIEW_NOT_OPEN(409, "출석이 기록되면 평가할 수 있어요."), // 출석이 기록되기 전에 평가·투표
    REVIEW_DEADLINE_PASSED(409, "평가할 수 있는 기한이 지났어요."), // 평가 기한이 지남
    CANNOT_REVIEW_SELF(400, "자기 자신은 평가하거나 투표할 수 없어요."), // 자기 자신을 평가·투표
    REVIEW_TARGET_NOT_FOUND(404, "이 모임에 참가하지 않은 사람이에요."), // 대상이 경기 참가자가 아님
    REVIEW_TARGET_ABSENT(409, "불참한 사람에게는 댓글만 남길 수 있어요."), // 불참한 사람에게 활약 평가·투표

    // AI 검사·타임아웃
    CONTENT_FLAGGED(400, "쓸 수 없는 표현이 있어요. 고쳐서 다시 시도해 주세요."), // 댓글이나 고친 홍보 문구가 AI 검사에 걸림
    MODERATION_UNAVAILABLE(503, "잠시 뒤 다시 시도해 주세요."), // AI 검사가 답하지 않음
    USER_TIMED_OUT(403, "지금은 댓글과 채팅을 쓸 수 없어요."), // 타임아웃 중에 댓글을 씀. details의 timeoutUntil에 끝나는 시간
    NOT_TIMED_OUT(409, "지금은 타임아웃 중이 아니에요."), // 타임아웃이 아닌데 해제 요청
    RELEASE_REQUEST_ALREADY_SENT(409, "이 클럽에는 이미 해제를 요청했어요."), // 이 타임아웃에서 그 클럽에 이미 요청함
    RELEASE_REQUEST_NOT_FOUND(404, "해제 요청을 찾을 수 없어요."), // 없거나 다른 클럽의 요청
    RELEASE_REQUEST_NOT_PENDING(409, "이미 처리된 해제 요청이에요."), // 이미 처리했거나 만료됨

    // 홍보
    PROMOTION_ALREADY_SENT(409, "홍보는 모집글마다 한 번만 보낼 수 있어요."), // 자동 홍보와 직접 홍보를 합쳐서 한 번
    PROMOTION_AUDIENCE_NOT_ALLOWED(400, "이 모집글은 고른 대상에게 홍보할 수 없어요."), // 예: '멤버만' 글을 클럽 밖으로, 기타 종목
    PROMOTION_NO_TARGET(409, "지금은 홍보를 받을 사람이 없어요."), // 보낸 것으로 치지 않는다

    // AI 영상 등급
    VIDEO_CONSENT_REQUIRED(409, "AI 영상 분석에 먼저 동의해 주세요."), // 동의 없이 처음 분석 요청
    INVALID_FRAME_COUNT(400, "사진 수가 맞지 않아요. 영상을 다시 골라 주세요."), // 사진 수가 정한 범위 밖
    VIDEO_ANALYSIS_NOT_FOUND(404, "분석 결과를 찾을 수 없어요."), // 없거나 지웠거나 남의 분석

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
