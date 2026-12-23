-- 2026-12-23 홍보 문구 초안과 자동 홍보 (이슈 #148, PRD v2 BR-93). 이미 쓰고 있는 DB에 한 번 실행한다. 빈 DB는 db/schema.sql만 실행하면 된다.

create table promotion_plans (
    auto_enabled bit not null,
    draft_ai_generated bit not null,
    post_id bigint not null,
    draft_message varchar(200),
    primary key (post_id)
) engine=InnoDB;

alter table notifications
    modify column type enum ('ALLIANCE_ACCEPTED','ALLIANCE_ENDED','ALLIANCE_REQUESTED','ATTENDANCE_NO_SHOW','ATTENDANCE_REQUESTED','CLUB_JOIN_APPROVED','CLUB_JOIN_REJECTED','CLUB_JOIN_REQUESTED','CLUB_KICKED','CLUB_PROMOTED','CLUB_ROLE_CHANGED','MESSAGE_REQUEST_ACCEPTED','MESSAGE_REQUEST_RECEIVED','MODERATION_WARNED','MVP_SELECTED','OWN_LEVEL_CHANGED','PARTICIPATION_CANCELLED','PARTICIPATION_CONFIRMED','POST_CANCELLED','POST_CLOSED','POST_SHORTAGE','PROMOTED_POST','PROMOTION_SENT','REVIEW_OPENED','SCHEDULE_CHANGED','TIMEOUT_RELEASE_DECIDED','TIMEOUT_RELEASE_REQUESTED','USER_TIMED_OUT') not null;

-- 이미 설정을 저장한 회원은 새 알림이 켜진 것으로 시작한다. 이 칸을 모르는 옛 서버도 저장할 수 있게 기본값을 남긴다
alter table notification_settings
    add column auto_promotion_sent bit default 1 not null;
