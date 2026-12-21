-- 2026-12-21 모집글 (FR-POST-07)
-- users 테이블이 이미 있는 DB에 한 번 실행한다. 빈 DB는 db/schema.sql만 실행하면 된다.

    create table posts (
        age_max integer,
        age_min integer,
        capacity integer not null,
        confirmed_count integer not null,
        deadline_custom bit not null,
        author_id bigint not null,
        created_at datetime(6) not null,
        deadline_at datetime(6) not null,
        end_at datetime(6) not null,
        id bigint not null auto_increment,
        start_at datetime(6) not null,
        sport_other varchar(20),
        title varchar(40) not null,
        place varchar(100) not null,
        description varchar(1000) not null,
        closed_reason enum ('CAPACITY','DEADLINE'),
        level_max enum ('ADVANCED','BEGINNER','ENTRY','INTERMEDIATE'),
        level_min enum ('ADVANCED','BEGINNER','ENTRY','INTERMEDIATE'),
        region enum ('BUK_GU','DONG_GU','GWANGSAN_GU','NAM_GU','SEO_GU') not null,
        required_gender enum ('FEMALE','MALE'),
        sport enum ('BADMINTON','BASEBALL','BASKETBALL','BOWLING','CLIMBING','CYCLING','FITNESS','FUTSAL','HIKING','OTHER','RUNNING','SOCCER','SWIMMING','TABLE_TENNIS','TENNIS','VOLLEYBALL') not null,
        status enum ('CANCELLED','CLOSED','ENDED','OPEN') not null,
        primary key (id)
    ) engine=InnoDB;

    create table post_images (
        sort_order integer not null,
        post_id bigint not null,
        image_url varchar(500) not null,
        primary key (sort_order, post_id),
        check ((sort_order>=0))
    ) engine=InnoDB;

    alter table post_images 
       add constraint FKo1i5va2d8de9mwq727vxh0s05 
       foreign key (post_id) 
       references posts (id);
