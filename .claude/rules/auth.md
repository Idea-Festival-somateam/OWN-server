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
- 비밀번호: 8~16자, 영문·숫자·특수문자 모두 포함 (`PASSWORD_POLICY_VIOLATION`). 저장은 단방향 해시.
- 닉네임 2~12자, 중복 불가 (`NICKNAME_DUPLICATED`).
- 이메일 인증코드: 6자리, 5분 만료 (`CODE_EXPIRED`), 재전송은 1분 뒤부터 (`CODE_RESEND_TOO_SOON`), 5번 틀리면 새 코드 (`CODE_ATTEMPTS_EXCEEDED`). 인증 뒤 30분 안에 가입해야 한다.
- 로그인 실패 횟수에 따른 잠금은 없다 (BR-14). 잠금을 만들지 않는다.
- JWT: Access 30분, Refresh 14일. 재발급마다 Refresh도 새로 준다. 이미 쓴 Refresh가 다시 오면 그 사용자의 토큰을 모두 폐기한다.
- 만료된 Access 토큰은 `TOKEN_EXPIRED`, 없거나 잘못된 토큰은 `UNAUTHORIZED`.
- 공개 API 목록은 `SecurityConfig`에 있고 기준은 contracts 각 페이지의 '권한' 열이다.

## 미정 (구현 전에 사용자에게 묻는다)

- JWT 서명 알고리즘, 클레임 이름, 키 공유 방식 (contracts/README.md '아직 없는 계약'). Nest와 같이 검증하므로 own-docs에 `jwt.md`가 생겨야 한다.
- 로그아웃 시 기존 Access 토큰 무효화 (PRD 13장)
- 로그인·인증코드 요청 속도 제한 (PRD 13장)

## 항상

- 사용자는 인증 토큰에서 꺼낸다. 본문·쿼리의 사용자 ID를 믿지 않는다.
- 비밀번호, 토큰, 인증코드는 로그·예외 메시지·응답에 넣지 않는다.
- 내부 예외와 개인정보를 응답에 그대로 내보내지 않는다. 사용자 문구는 `ErrorCode`의 message만 쓴다.
