-- 2026-12-23 걸린 횟수, 타임아웃, 해제 요청, 걸린 글 보관 (이슈 #144, PRD v2 BR-79~85). 이미 쓰고 있는 DB에 한 번 실행한다. 빈 DB는 db/schema.sql만 실행하면 된다.

    create table flagged_contents (
        flagged_at datetime(6) not null,
        id bigint not null auto_increment,
        strike_id bigint not null,
        categories varchar(60) not null,
        content varchar(2000) not null,
        source enum ('COMMENT','GROUP_CHAT') not null,
        primary key (id)
    ) engine=InnoDB;

    create table moderated_messages (
        checked_at datetime(6) not null,
        message_id bigint not null,
        categories varchar(60) not null,
        primary key (message_id)
    ) engine=InnoDB;

    create table moderation_strikes (
        strike_count integer not null,
        flagged_at datetime(6) not null,
        id bigint not null auto_increment,
        timeout_until datetime(6),
        user_id bigint not null,
        primary key (id)
    ) engine=InnoDB;

    create table timeout_release_requests (
        club_id bigint not null,
        created_at datetime(6) not null,
        id bigint not null auto_increment,
        strike_id bigint not null,
        timeout_until datetime(6) not null,
        user_id bigint not null,
        message varchar(200) not null,
        status enum ('EXPIRED','KEPT','PENDING','RELEASED') not null,
        primary key (id)
    ) engine=InnoDB;

    create index idx_flagged_contents_strike
       on flagged_contents (strike_id);

    create index idx_flagged_contents_flagged_at
       on flagged_contents (flagged_at);

    create index idx_moderated_messages_checked_at
       on moderated_messages (checked_at);

    create index idx_moderation_strikes_user
       on moderation_strikes (user_id);

    create index idx_timeout_release_requests_club
       on timeout_release_requests (club_id, status);

    create index idx_timeout_release_requests_user
       on timeout_release_requests (user_id, status);

    alter table timeout_release_requests
       add constraint uk_timeout_release_requests_strike_club unique (strike_id, club_id);
