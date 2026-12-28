-- 2026-12-28 QR 출석과 "방장이 안 왔어요". 이미 쓰고 있는 DB에 한 번 실행한다. 빈 DB는 db/schema.sql만 실행하면 된다.

alter table posts
    add column latitude float(53),
    add column longitude float(53);

alter table attendance_sheets
    add column qr_token varchar(40),
    add column qr_opened_at datetime(6),
    add column host_absent_at datetime(6);

create table host_absent_reports (
    id bigint not null auto_increment,
    post_id bigint not null,
    user_id bigint not null,
    primary key (id),
    constraint uk_host_absent_reports_post_user unique (post_id, user_id)
) engine=InnoDB;
