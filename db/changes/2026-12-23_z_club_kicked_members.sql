-- 2026-12-23 클럽 강퇴 목록 (이슈 #134, PRD v2 BR-46). 이미 쓰고 있는 DB에 한 번 실행한다. 빈 DB는 db/schema.sql만 실행하면 된다.

    create table club_kicked_members (
        club_id bigint not null,
        id bigint not null auto_increment,
        kicked_at datetime(6) not null,
        user_id bigint not null,
        primary key (id),
        constraint uk_club_kicked_members_club_user unique (club_id, user_id),
        index idx_club_kicked_members_user (user_id)
    ) engine=InnoDB;
