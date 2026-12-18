// 대화가 압축된 뒤: 핵심 규칙을 다시 넣는다. stdout이 Claude의 컨텍스트로 들어간다.
process.stdout.write(`[OWN Spring 핵심 규칙 — 압축 뒤 다시 넣음]
1. PRD(docs/PRD.md)에 없는 정책은 만들지 않는다. [미정 Q-n], PRD 13장의 '미정' 항목에 걸리면 멈추고 사용자에게 묻는다.
2. API 경로·필드·상태 코드·에러 코드는 docs/contracts/api 그대로. 실패는 throw new BusinessException(ErrorCode.X). 새 에러 코드는 먼저 사용자에게 알린다.
3. 사용자는 인증 토큰에서 꺼낸다. 요청 본문·쿼리의 사용자 ID를 믿지 않는다.
4. 모집글 상태는 PRD 6장 전이표대로만 바꾼다. 마감·종료는 서버 시간으로 판단한다.
5. 비밀번호·토큰·인증코드는 로그에 남기지 않는다.
6. docs/는 고치지 않는다 (own-docs 레포에서 고친다).
7. 완료 기준: 서버 검증, 권한, 상태 변경, 실패 조건까지 구현하고 테스트. 끝나면 prd-checker, backend-reviewer로 검토.
`);
