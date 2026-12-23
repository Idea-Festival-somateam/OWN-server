-- 2026-12-23 참가 조건에 출석률 더하기 (이슈 #139, PRD v2 BR-69). 이미 쓰고 있는 DB에 한 번 실행한다. 빈 DB는 db/schema.sql만 실행하면 된다.
-- 있던 모집글은 값이 null이라 출석률 조건이 없다.

    alter table posts
        add column attendance_rate_min integer;
