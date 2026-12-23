-- 2026-12-23 내 클럽 목록용 인덱스 (이슈 #132). 이미 쓰고 있는 DB에 한 번 실행한다. 빈 DB는 db/schema.sql만 실행하면 된다.
-- 배포 스크립트가 이름순으로 실행한다. 테이블을 만드는 2026-12-23_clubs.sql과 2026-12-23_club_join_requests.sql보다 뒤에 와야 해서 z를 붙였다.

create index idx_club_members_user
   on club_members (user_id);

create index idx_club_join_requests_pending_user
   on club_join_requests (pending_user_id);
