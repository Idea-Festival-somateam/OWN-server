-- 2026-12-23 OWN 등급과 모집글 수준 조건의 기준 (이슈 #140, PRD v2 BR-102~107). 이미 쓰고 있는 DB에 한 번 실행한다. 빈 DB는 db/schema.sql만 실행하면 된다.

alter table posts
    add column level_basis enum ('OWN_LEVEL','SELF') default 'SELF' not null after level_max;

    create table own_level_games (
        applied_at datetime(6) not null,
        post_id bigint not null,
        primary key (post_id)
    ) engine=InnoDB;

    create table own_levels (
        recent varchar(5) not null,
        id bigint not null auto_increment,
        user_id bigint not null,
        level enum ('ADVANCED','BEGINNER','ENTRY','INTERMEDIATE') not null,
        sport enum ('BADMINTON','BASEBALL','BASKETBALL','BOWLING','CLIMBING','CYCLING','FITNESS','FUTSAL','HIKING','OTHER','RUNNING','SOCCER','SWIMMING','TABLE_TENNIS','TENNIS','VOLLEYBALL') not null,
        primary key (id)
    ) engine=InnoDB;

    alter table own_levels 
       add constraint uk_own_levels_user_sport unique (user_id, sport);
