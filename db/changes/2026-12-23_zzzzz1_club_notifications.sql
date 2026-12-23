-- 2026-12-23 클럽 알림 (이슈 #135, PRD v2 BR-108). 이미 쓰고 있는 DB에 한 번 실행한다. 빈 DB는 db/schema.sql만 실행하면 된다.

alter table notifications
    modify column type enum ('ALLIANCE_ACCEPTED','ALLIANCE_ENDED','ALLIANCE_REQUESTED','CLUB_JOIN_APPROVED','CLUB_JOIN_REJECTED','CLUB_JOIN_REQUESTED','CLUB_KICKED','CLUB_ROLE_CHANGED','MESSAGE_REQUEST_ACCEPTED','MESSAGE_REQUEST_RECEIVED','PARTICIPATION_CANCELLED','PARTICIPATION_CONFIRMED','POST_CANCELLED','POST_CLOSED','SCHEDULE_CHANGED') not null;

-- 이미 설정을 저장한 회원은 새 알림이 켜진 것으로 시작한다. 배포하는 동안이나 되돌렸을 때 이 칸을 모르는 옛 서버도 저장할 수 있게 기본값을 남긴다
alter table notification_settings
    add column club_join_request bit default 1 not null,
    add column club_join_result bit default 1 not null;
