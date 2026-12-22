-- 2026-12-22 알림 설정 (이슈 #32)
-- 이미 쓰고 있는 DB에 한 번 실행한다. 빈 DB는 db/schema.sql만 실행하면 된다.
-- 행이 없는 회원은 모두 켜져 있다고 본다. 필수 알림(참가 확정, 일정 변경)은 칸이 없다.

    create table notification_settings (
        chat_banner bit not null,
        message_request bit not null,
        participation_cancelled bit not null,
        post_cancelled bit not null,
        post_closed bit not null,
        user_id bigint not null,
        primary key (user_id)
    ) engine=InnoDB;
