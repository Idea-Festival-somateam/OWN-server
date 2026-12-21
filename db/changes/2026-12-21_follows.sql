-- 2026-12-21 팔로우 (이슈 #27, PRD BR-27, FR-PROF-06)
-- users 테이블이 이미 있는 DB에 한 번 실행한다. 빈 DB는 db/schema.sql만 실행하면 된다.

    create table follows (
        followed_at datetime(6) not null,
        followee_id bigint not null,
        follower_id bigint not null,
        id bigint not null auto_increment,
        primary key (id)
    ) engine=InnoDB;

    create index idx_follows_followee_id_id 
       on follows (followee_id, id);

    alter table follows 
       add constraint uk_follows_follower_followee unique (follower_id, followee_id);

    alter table follows 
       add constraint FKeo7hqi2bt2vdwk6mpu0w2ihyb 
       foreign key (followee_id) 
       references users (id);

    alter table follows 
       add constraint FKqnkw0cwwh6572nyhvdjqlr163 
       foreign key (follower_id) 
       references users (id);
