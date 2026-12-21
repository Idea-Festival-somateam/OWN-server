-- 2026-12-21 차단 (이슈 #25, PRD BR-25, FR-SAFE-02)
-- users 테이블이 이미 있는 DB에 한 번 실행한다. 빈 DB는 db/schema.sql만 실행하면 된다.

    create table blocks (
        blocked_at datetime(6) not null,
        blocked_id bigint not null,
        blocker_id bigint not null,
        id bigint not null auto_increment,
        primary key (id)
    ) engine=InnoDB;

    create index idx_blocks_blocker_id_id 
       on blocks (blocker_id, id);

    alter table blocks 
       add constraint uk_blocks_blocker_blocked unique (blocker_id, blocked_id);

    alter table blocks 
       add constraint FKjcracc6rem4ddb6gtkaxhfsvu 
       foreign key (blocked_id) 
       references users (id);

    alter table blocks 
       add constraint FKl05bxnwmimx5n5tsgrgnguvu6 
       foreign key (blocker_id) 
       references users (id);
