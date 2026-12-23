-- 2026-12-23 클럽 연합과 연합 알림 (이슈 #149, PRD v2 BR-50~53, BR-108). 이미 쓰고 있는 DB에 한 번 실행한다. 빈 DB는 db/schema.sql만 실행하면 된다.

    create table club_alliance_requests (
        created_at datetime(6) not null,
        expires_at datetime(6) not null,
        from_club_id bigint not null,
        id bigint not null auto_increment,
        to_club_id bigint not null,
        pending_pair varchar(41),
        status enum ('ACCEPTED','EXPIRED','PENDING','REJECTED') not null,
        primary key (id)
    ) engine=InnoDB;

    create table club_alliances (
        allied_at datetime(6) not null,
        club_a_id bigint not null,
        club_b_id bigint not null,
        id bigint not null auto_increment,
        primary key (id)
    ) engine=InnoDB;

    create index idx_club_alliance_requests_to
       on club_alliance_requests (to_club_id, status);

    create index idx_club_alliance_requests_from
       on club_alliance_requests (from_club_id);

    alter table club_alliance_requests
       add constraint uk_club_alliance_requests_pending_pair unique (pending_pair);

    create index idx_club_alliances_club_b
       on club_alliances (club_b_id);

    alter table club_alliances
       add constraint uk_club_alliances_clubs unique (club_a_id, club_b_id);

alter table notifications
    add column club_id bigint,
    modify column type enum ('ALLIANCE_ACCEPTED','ALLIANCE_ENDED','ALLIANCE_REQUESTED','MESSAGE_REQUEST_ACCEPTED','MESSAGE_REQUEST_RECEIVED','PARTICIPATION_CANCELLED','PARTICIPATION_CONFIRMED','POST_CANCELLED','POST_CLOSED','SCHEDULE_CHANGED') not null;

-- 이미 설정을 저장한 회원은 연합 알림이 켜진 것으로 시작한다. 배포하는 동안이나 되돌렸을 때 이 칸을 모르는 옛 서버도 저장할 수 있게 기본값을 남긴다
alter table notification_settings
    add column alliance bit default 1 not null;
