-- 2026-12-21 프로필: 자기소개, 활동 지역, 관심 종목·수준, 선호 시간 (이슈 #20, PRD BR-17~19a)
-- users, terms_agreements 테이블이 이미 있는 DB에 한 번 실행한다. 빈 DB는 db/schema.sql만 실행하면 된다.

    alter table users
       add column bio varchar(150);

    create table user_preferred_times (
        display_order integer not null,
        user_id bigint not null,
        preferred_time enum ('WEEKDAY_AFTERNOON','WEEKDAY_EVENING','WEEKDAY_MORNING','WEEKDAY_NIGHT','WEEKEND_AFTERNOON','WEEKEND_EVENING','WEEKEND_MORNING','WEEKEND_NIGHT') not null,
        primary key (display_order, user_id),
        check ((display_order>=0))
    ) engine=InnoDB;

    create table user_regions (
        display_order integer not null,
        user_id bigint not null,
        region enum ('BUK_GU','DONG_GU','GWANGSAN_GU','NAM_GU','SEO_GU') not null,
        primary key (display_order, user_id),
        check ((display_order>=0))
    ) engine=InnoDB;

    create table user_sports (
        display_order integer not null,
        user_id bigint not null,
        sport_other varchar(20),
        sport enum ('BADMINTON','BASEBALL','BASKETBALL','BOWLING','CLIMBING','CYCLING','FITNESS','FUTSAL','HIKING','OTHER','RUNNING','SOCCER','SWIMMING','TABLE_TENNIS','TENNIS','VOLLEYBALL') not null,
        sport_level enum ('ADVANCED','BEGINNER','ENTRY','INTERMEDIATE') not null,
        primary key (display_order, user_id),
        check ((display_order>=0))
    ) engine=InnoDB;

    alter table user_preferred_times
       add constraint FK9p9o7vgwanlisymjo53t2s76o
       foreign key (user_id)
       references users (id);

    alter table user_regions
       add constraint FKmtfgfn1s2lfkpgicunq4sw80c
       foreign key (user_id)
       references users (id);

    alter table user_sports
       add constraint FKmld8kvvh08uhb0jn8ns051ixm
       foreign key (user_id)
       references users (id);
