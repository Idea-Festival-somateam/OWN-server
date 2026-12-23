-- 2026-12-23 클럽과 클럽 멤버 (이슈 #131, PRD v2 BR-31~36, BR-40)
-- 이미 쓰고 있는 DB에 한 번 실행한다. 빈 DB는 db/schema.sql만 실행하면 된다.

    create table clubs (
        capacity integer not null,
        member_count integer not null,
        created_at datetime(6) not null,
        id bigint not null auto_increment,
        name varchar(20) not null,
        name_key varchar(20) not null,
        sport_other varchar(20),
        description varchar(150),
        image_url varchar(500),
        join_type enum ('APPROVAL','INSTANT') not null,
        region enum ('BUK_GU','DONG_GU','GWANGSAN_GU','NAM_GU','SEO_GU') not null,
        sport enum ('BADMINTON','BASEBALL','BASKETBALL','BOWLING','CLIMBING','CYCLING','FITNESS','FUTSAL','HIKING','OTHER','RUNNING','SOCCER','SWIMMING','TABLE_TENNIS','TENNIS','VOLLEYBALL') not null,
        primary key (id)
    ) engine=InnoDB;

    create table club_members (
        club_id bigint not null,
        id bigint not null auto_increment,
        joined_at datetime(6) not null,
        user_id bigint not null,
        role enum ('LEADER','MEMBER','STAFF') not null,
        primary key (id)
    ) engine=InnoDB;

    alter table clubs 
       add constraint uk_clubs_name_key unique (name_key);

    alter table club_members 
       add constraint uk_club_members_club_user unique (club_id, user_id);
