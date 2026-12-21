-- 2026-12-22 안 읽은 알림 수·모두 읽음용 인덱스 (이슈 #31)
-- 2026-12-22_notifications.sql을 실행한 DB에 한 번 실행한다. 빈 DB는 db/schema.sql만 실행하면 된다.

    create index idx_notifications_user_read
       on notifications (user_id, is_read);
