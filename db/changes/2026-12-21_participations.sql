-- 2026-12-21 참가 신청 (FR-JOIN-01)
-- posts 테이블이 이미 있는 DB에 한 번 실행한다. 빈 DB는 db/schema.sql만 실행하면 된다.

    create table participations (
        cancelled_at datetime(6),
        confirmed_user_id bigint,
        created_at datetime(6) not null,
        id bigint not null auto_increment,
        post_id bigint not null,
        user_id bigint not null,
        status enum ('CANCELLED','CONFIRMED') not null,
        primary key (id)
    ) engine=InnoDB;

    create index idx_participations_post_user 
       on participations (post_id, user_id);

    alter table participations 
       add constraint uk_participations_post_confirmed_user unique (post_id, confirmed_user_id);
