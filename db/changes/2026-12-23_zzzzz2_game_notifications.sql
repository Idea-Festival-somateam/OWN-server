-- 2026-12-23 출석·평가·MVP·OWN 등급 알림 (이슈 #141, PRD v2 BR-108). 이미 쓰고 있는 DB에 한 번 실행한다. 빈 DB는 db/schema.sql만 실행하면 된다.

alter table notifications
    modify column type enum ('ALLIANCE_ACCEPTED','ALLIANCE_ENDED','ALLIANCE_REQUESTED','ATTENDANCE_NO_SHOW','ATTENDANCE_REQUESTED','CLUB_JOIN_APPROVED','CLUB_JOIN_REJECTED','CLUB_JOIN_REQUESTED','CLUB_KICKED','CLUB_ROLE_CHANGED','MESSAGE_REQUEST_ACCEPTED','MESSAGE_REQUEST_RECEIVED','MVP_SELECTED','OWN_LEVEL_CHANGED','PARTICIPATION_CANCELLED','PARTICIPATION_CONFIRMED','POST_CANCELLED','POST_CLOSED','REVIEW_OPENED','SCHEDULE_CHANGED') not null;

-- 이미 설정을 저장한 회원은 새 알림이 켜진 것으로 시작한다. 이 칸을 모르는 옛 서버도 저장할 수 있게 기본값을 남긴다
alter table notification_settings
    add column game_review bit default 1 not null,
    add column own_level_changed bit default 1 not null;

-- 보낸 시간. 서버를 다시 켜도 같은 알림이 두 번 가지 않게 한다
alter table attendance_sheets
    add column mvp_notified_at datetime(6),
    add column reminded_at datetime(6),
    add column requested_at datetime(6);
