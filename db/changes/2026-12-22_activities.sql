-- 2026-12-22 활동 내역 (이슈 #68, PRD FR-MY-03)
-- users, posts 테이블이 이미 있는 DB에 한 번 실행한다. 빈 DB는 db/schema.sql만 실행하면 된다.
-- 이 SQL을 실행하기 전에 일어난 모집·참가 내역은 남아 있지 않다 (기록은 이 기능이 배포된 뒤부터 쌓인다).

    create table activities (
        id bigint not null auto_increment,
        occurred_at datetime(6) not null,
        post_id bigint not null,
        user_id bigint not null,
        type enum ('ENDED','JOINED','PARTICIPATION_CANCELLED','POST_CANCELLED','POST_CREATED') not null,
        primary key (id)
    ) engine=InnoDB;

    create index idx_activities_user_id_id 
       on activities (user_id, id);

    create index idx_activities_post_id 
       on activities (post_id);
