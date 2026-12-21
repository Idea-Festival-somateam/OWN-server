-- 2026-12-22 모집글 목록 (이슈 #62, #63)
-- 2026-12-21_posts.sql을 이미 실행한 DB에 한 번 실행한다. 빈 DB는 db/schema.sql만 실행하면 된다.
-- start_hour는 시작 시각의 시(한국 시간)이며 시간대 필터에 쓴다.

    alter table posts
       add column start_hour integer not null default 0;

    update posts set start_hour = hour(convert_tz(start_at, '+00:00', '+09:00'));

    alter table posts
       alter column start_hour drop default;

    create index idx_posts_status_start 
       on posts (status, start_at);

    create index idx_posts_status_created 
       on posts (status, created_at);

    create index idx_posts_status_deadline 
       on posts (status, deadline_at);

    create index idx_posts_author_start 
       on posts (author_id, start_at);
