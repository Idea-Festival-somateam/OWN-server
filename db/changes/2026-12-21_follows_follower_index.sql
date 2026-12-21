-- 2026-12-21 팔로잉 목록 인덱스 (이슈 #28, PRD FR-PROF-07)
-- 2026-12-21_follows.sql을 실행한 DB에 한 번 실행한다. 빈 DB는 db/schema.sql만 실행하면 된다.
-- ddl-auto=validate는 인덱스를 검사하지 않으므로, 이 파일을 실행하지 않아도 서버는 뜨지만 팔로잉 목록이 느려진다.

    create index idx_follows_follower_id_id 
       on follows (follower_id, id);
