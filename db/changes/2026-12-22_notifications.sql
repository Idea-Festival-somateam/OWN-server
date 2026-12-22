-- 2026-12-22 앱 내 알림 (이슈 #30)
-- 이미 쓰고 있는 DB에 한 번 실행한다. 빈 DB는 db/schema.sql만 실행하면 된다.

    create table notifications (
        is_read bit not null,
        created_at datetime(6) not null,
        id bigint not null auto_increment,
        post_id bigint,
        request_id bigint,
        user_id bigint not null,
        title varchar(50) not null,
        body varchar(255) not null,
        type enum ('MESSAGE_REQUEST_ACCEPTED','MESSAGE_REQUEST_RECEIVED','PARTICIPATION_CANCELLED','PARTICIPATION_CONFIRMED','POST_CANCELLED','POST_CLOSED','SCHEDULE_CHANGED') not null,
        primary key (id)
    ) engine=InnoDB;

    create index idx_notifications_user_id_id
       on notifications (user_id, id);
