-- 2026-12-23 출석 기록과 대리인 (이슈 #137, PRD v2 BR-54~57). 이미 쓰고 있는 DB에 한 번 실행한다. 빈 DB는 db/schema.sql만 실행하면 된다.

    create table attendance_sheets (
        auto_recorded bit not null,
        deputy_member_id bigint,
        deputy_participation_id bigint,
        deputy_user_id bigint,
        id bigint not null auto_increment,
        post_id bigint not null,
        recorded_at datetime(6),
        primary key (id),
        constraint uk_attendance_sheets_post unique (post_id)
    ) engine=InnoDB;

    create table attendances (
        id bigint not null auto_increment,
        post_id bigint not null,
        user_id bigint not null,
        status enum ('EXCUSED','LATE','NO_SHOW','PRESENT') not null,
        primary key (id),
        constraint uk_attendances_post_user unique (post_id, user_id),
        index idx_attendances_user (user_id)
    ) engine=InnoDB;
