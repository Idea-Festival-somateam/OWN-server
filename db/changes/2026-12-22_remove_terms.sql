-- 2026-12-22 약관 동의 삭제 (앱이 가입에서 약관 단계를 뺌)
-- 이미 쓰는 DB에 한 번 실행한다. 빈 DB는 db/schema.sql만 실행하면 된다.
-- 약관 동의 기록이 모두 지워지고 되돌릴 수 없으니 먼저 백업한다 (deploy/backup.sh).

    drop table terms_agreements;
