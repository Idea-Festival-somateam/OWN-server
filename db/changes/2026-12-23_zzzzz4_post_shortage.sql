-- 2026-12-23 인원 부족 알림 (이슈 #146, PRD v2 BR-86, BR-108). 이미 쓰고 있는 DB에 한 번 실행한다. 빈 DB는 db/schema.sql만 실행하면 된다.

alter table notifications
    modify column type enum ('ALLIANCE_ACCEPTED','ALLIANCE_ENDED','ALLIANCE_REQUESTED','ATTENDANCE_NO_SHOW','ATTENDANCE_REQUESTED','CLUB_JOIN_APPROVED','CLUB_JOIN_REJECTED','CLUB_JOIN_REQUESTED','CLUB_KICKED','CLUB_ROLE_CHANGED','MESSAGE_REQUEST_ACCEPTED','MESSAGE_REQUEST_RECEIVED','MODERATION_WARNED','MVP_SELECTED','OWN_LEVEL_CHANGED','PARTICIPATION_CANCELLED','PARTICIPATION_CONFIRMED','POST_CANCELLED','POST_CLOSED','POST_SHORTAGE','REVIEW_OPENED','SCHEDULE_CHANGED','TIMEOUT_RELEASE_DECIDED','TIMEOUT_RELEASE_REQUESTED','USER_TIMED_OUT') not null;

-- 이미 설정을 저장한 회원은 새 알림이 켜진 것으로 시작한다. 이 칸을 모르는 옛 서버도 저장할 수 있게 기본값을 남긴다
alter table notification_settings
    add column post_shortage bit default 1 not null;

alter table posts
    add column shortage_check_at datetime(6),
    add column shortage_done bit default 0 not null;

-- 마감까지 24시간이 남지 않은 채로 쓴 글에는 보내지 않는다. 나머지는 마감 24시간 전에 본다
update posts set shortage_done = 1 where created_at > timestampadd(hour, -24, deadline_at);
update posts set shortage_check_at = timestampadd(hour, -24, deadline_at)
where status in ('OPEN', 'CLOSED') and shortage_done = 0;
