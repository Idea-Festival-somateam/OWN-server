-- 2026-12-23 클럽 모집글 (이슈 #136, PRD v2 BR-29~30). 이미 쓰고 있는 DB에 한 번 실행한다. 빈 DB는 db/schema.sql만 실행하면 된다.
-- 있던 모집글은 두 값이 null인 개인 모집글이 된다.

    alter table posts
        add column club_id bigint,
        add column join_scope enum ('ANYONE','MEMBERS_ONLY'),
        add index idx_posts_club_status (club_id, status);
