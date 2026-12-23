-- 2026-12-23 AI 영상 등급 (이슈 #150, PRD v2 BR-95~101). 이미 쓰고 있는 DB에 한 번 실행한다. 빈 DB는 db/schema.sql만 실행하면 된다.
-- 옛 서버로 되돌릴 때는 옛 서버가 읽지 못하는 알림을 먼저 지운다:
--   delete from notifications where type = 'VIDEO_ANALYSIS_FINISHED';

create table video_analyses (
    balance_score integer,
    finish_score integer,
    motion_score integer,
    ready_score integer,
    created_at datetime(6) not null,
    finished_at datetime(6),
    id bigint not null auto_increment,
    user_id bigint not null,
    improvements varchar(1000),
    strengths varchar(1000),
    confidence enum ('HIGH','LOW','MEDIUM'),
    failure_reason enum ('AI_ERROR','NOT_EXERCISE','NO_PERSON','TOO_DARK'),
    motion varchar(40) not null,
    status enum ('ANALYZING','DONE','FAILED') not null,
    primary key (id)
) engine=InnoDB;

create table video_consents (
    consented_at datetime(6) not null,
    user_id bigint not null,
    primary key (user_id)
) engine=InnoDB;

create index idx_video_analyses_user_motion 
   on video_analyses (user_id, motion, status, id);

create index idx_video_analyses_status_created 
   on video_analyses (status, created_at);

alter table notifications
    add column analysis_id bigint,
    modify column type enum ('ALLIANCE_ACCEPTED','ALLIANCE_ENDED','ALLIANCE_REQUESTED','ATTENDANCE_NO_SHOW','ATTENDANCE_REQUESTED','CLUB_JOIN_APPROVED','CLUB_JOIN_REJECTED','CLUB_JOIN_REQUESTED','CLUB_KICKED','CLUB_PROMOTED','CLUB_ROLE_CHANGED','MESSAGE_REQUEST_ACCEPTED','MESSAGE_REQUEST_RECEIVED','MODERATION_WARNED','MVP_SELECTED','OWN_LEVEL_CHANGED','PARTICIPATION_CANCELLED','PARTICIPATION_CONFIRMED','POST_CANCELLED','POST_CLOSED','POST_SHORTAGE','PROMOTED_POST','PROMOTION_SENT','REVIEW_OPENED','SCHEDULE_CHANGED','TIMEOUT_RELEASE_DECIDED','TIMEOUT_RELEASE_REQUESTED','USER_TIMED_OUT','VIDEO_ANALYSIS_FINISHED') not null;

-- 이미 설정을 저장한 회원은 새 알림이 켜진 것으로 시작한다. 이 칸을 모르는 옛 서버도 저장할 수 있게 기본값을 남긴다
alter table notification_settings
    add column video_analysis bit default 1 not null;
