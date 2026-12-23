-- 2026-12-23 클럽 가입 신청 (이슈 #133, PRD v2 BR-36, BR-38). 외래 키가 없어서 2026-12-23_clubs.sql과 어느 쪽을 먼저 실행해도 된다.
-- 이미 쓰고 있는 DB에 한 번 실행한다. 빈 DB는 db/schema.sql만 실행하면 된다.

    create table club_join_requests (
        club_id bigint not null,
        created_at datetime(6) not null,
        expires_at datetime(6) not null,
        id bigint not null auto_increment,
        pending_user_id bigint,
        user_id bigint not null,
        status enum ('APPROVED','CANCELLED','EXPIRED','PENDING','REJECTED') not null,
        primary key (id)
    ) engine=InnoDB;

    create index idx_club_join_requests_status_expires
       on club_join_requests (status, expires_at);

    alter table club_join_requests
       add constraint uk_club_join_requests_club_pending_user unique (club_id, pending_user_id);
