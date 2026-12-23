-- 2026-12-23 모집글 홍보 보내기 (이슈 #147, PRD v2 BR-88~92). 이미 쓰고 있는 DB에 한 번 실행한다. 빈 DB는 db/schema.sql만 실행하면 된다.

create table promotions (
    ai_generated bit not null,
    club_count integer not null,
    is_auto bit not null,
    user_count integer not null,
    post_id bigint not null,
    sender_id bigint not null,
    sent_at datetime(6) not null,
    message varchar(200) not null,
    primary key (post_id)
) engine=InnoDB;

alter table notifications
    modify column type enum ('ALLIANCE_ACCEPTED','ALLIANCE_ENDED','ALLIANCE_REQUESTED','ATTENDANCE_NO_SHOW','ATTENDANCE_REQUESTED','CLUB_JOIN_APPROVED','CLUB_JOIN_REJECTED','CLUB_JOIN_REQUESTED','CLUB_KICKED','CLUB_PROMOTED','CLUB_ROLE_CHANGED','MESSAGE_REQUEST_ACCEPTED','MESSAGE_REQUEST_RECEIVED','MODERATION_WARNED','MVP_SELECTED','OWN_LEVEL_CHANGED','PARTICIPATION_CANCELLED','PARTICIPATION_CONFIRMED','POST_CANCELLED','POST_CLOSED','POST_SHORTAGE','PROMOTED_POST','REVIEW_OPENED','SCHEDULE_CHANGED','TIMEOUT_RELEASE_DECIDED','TIMEOUT_RELEASE_REQUESTED','USER_TIMED_OUT') not null;

-- 이 칸을 모르는 옛 서버도 저장할 수 있게 기본값을 남긴다. 이미 있는 알림에는 AI가 쓴 문구가 없다
alter table notifications
    add column ai_generated bit default 0 not null;

-- 이미 설정을 저장한 회원은 새 알림이 켜진 것으로 시작한다
alter table notification_settings
    add column promoted_post bit default 1 not null,
    add column club_promotion bit default 1 not null;

-- 오늘 받은 추천 모임 알림 수를 세고, 홍보할 사람을 지역으로 찾는다
create index idx_notifications_user_type_created
   on notifications (user_id, type, created_at);

create index idx_user_regions_region_user
   on user_regions (region, user_id);
