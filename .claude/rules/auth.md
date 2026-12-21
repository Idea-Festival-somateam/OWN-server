---
paths:
  - "src/**/auth/**"
  - "src/**/user/**"
  - "src/**/global/config/**"
  - "src/**/global/security/**"
---

# 인증·보안 (PRD 5.3, 10.4, 13장 · contracts/api/01-auth.md, 00-common.md)

## 정한 것

- 가입: 이메일, 비밀번호, 닉네임, 생년월일, 성별 모두 필수. 만 14세 이상 (`UNDER_AGE`). 필수 약관 미동의는 `REQUIRED_TERMS_NOT_AGREED`.
- 비밀번호: 8~16자, 영문·숫자·특수문자 모두 포함, 이 세 가지만 (한글·공백 불가, `PASSWORD_POLICY_VIOLATION`). 저장은 단방향 해시. 검사는 `SignupPolicy`.
- 닉네임 2~12자, 한글·영문·숫자·밑줄만, 중복 불가 (`NICKNAME_DUPLICATED`). 영문 대소문자만 달라도 중복이다. 가입과 프로필 수정 모두 `Nicknames`를 쓴다.
- 이메일 인증코드: 6자리, 5분 만료 (`CODE_EXPIRED`), 재전송은 1분 뒤부터 (`CODE_RESEND_TOO_SOON`), 5번 틀리면 새 코드 (`CODE_ATTEMPTS_EXCEEDED`). 인증 뒤 30분 안에 가입해야 한다.
- 로그인 실패 횟수에 따른 잠금은 없다 (BR-14). 잠금을 만들지 않는다.
- 요청 속도 제한 (`RATE_LIMITED`): 인증코드는 같은 이메일로 1시간에 5번 (`EmailCodeStore`), 로그인은 같은 IP에서 1분에 30번 (`LoginRateLimiter`, 성공·실패 모두 셈).
- 인증코드 메일은 Gmail SMTP로 보낸다. 계정과 앱 비밀번호는 환경 변수로만 넣는다.
- 공개 API 목록은 `SecurityConfig`에 있고 기준은 contracts 각 페이지의 '권한' 열이다.

## JWT (원문: `docs/contracts/jwt.md`, Nest와 같은 약속)

- RS256. 개인 키 `JWT_PRIVATE_KEY`, 공개 키 `JWT_PUBLIC_KEY`, 키 이름 `JWT_KEY_ID`(헤더 `kid`)는 환경 변수로 받는다.
- Access 30분, Refresh 14일. 클레임은 `iss`=own-spring, `aud`=own, `sub`=userId(문자열), `token_use`, `jti`, `iat`, `exp`만. Refresh에는 `fam`(묶음 ID)이 더 있다.
- 검증 6가지(alg, kid·서명, iss·aud, token_use=access, sub 숫자, exp)를 모두 확인한다. **시간 허용 오차는 0이다.** Spring Security의 기본 시간 검증은 60초 여유가 있으니 0으로 바꾼다.
- 1~5번 실패나 토큰 없음은 `UNAUTHORIZED`, 서명이 맞고 만료만 된 경우만 `TOKEN_EXPIRED`.
- Refresh는 Redis에 기록하고 '사용함'과 쓴 시각을 원자적으로 남긴다. 재사용이 쓴 지 10초 안이면 그 묶음만, 넘으면 그 사용자의 묶음 전부를 폐기한다. 응답은 모두 `REFRESH_TOKEN_INVALID`.
- 로그아웃은 항상 204. 서명이 맞고 `sub`가 요청한 사용자와 같을 때만 그 묶음을 폐기한다. Access 토큰은 막지 않는다.

## 항상

- 사용자는 인증 토큰에서 꺼낸다. 본문·쿼리의 사용자 ID를 믿지 않는다.
- 비밀번호, 토큰, 인증코드는 로그·예외 메시지·응답에 넣지 않는다.
- 내부 예외와 개인정보를 응답에 그대로 내보내지 않는다. 사용자 문구는 `ErrorCode`의 message만 쓴다.
