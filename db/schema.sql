-- OWN Spring 서버 DB 구조 (MySQL 8). 빈 DB를 처음 만들 때 이 파일을 한 번 실행한다.
-- 서버는 ddl-auto=validate라서 테이블·칼럼이 엔티티와 다르면 시작하지 않는다.
-- 이미 쓰고 있는 DB에는 이 파일 대신 db/changes/의 SQL을 날짜 순서대로, 아직 실행하지 않은 것만 실행한다.
-- SchemaFileTest가 이 파일을 엔티티와 비교한다. 엔티티를 바꾸면 build/generated-schema.sql 내용으로 바꾸고
-- db/changes/에 변경 SQL을 더한다. 이 설명 줄('--')은 비교하지 않는다.

    create table activities (
        id bigint not null auto_increment,
        occurred_at datetime(6) not null,
        post_id bigint not null,
        user_id bigint not null,
        type enum ('ENDED','JOINED','PARTICIPATION_CANCELLED','POST_CANCELLED','POST_CREATED') not null,
        primary key (id)
    ) engine=InnoDB;

    create table attendance_sheets (
        auto_recorded bit not null,
        deputy_member_id bigint,
        deputy_participation_id bigint,
        deputy_user_id bigint,
        host_absent_at datetime(6),
        id bigint not null auto_increment,
        mvp_notified_at datetime(6),
        post_id bigint not null,
        qr_opened_at datetime(6),
        recorded_at datetime(6),
        reminded_at datetime(6),
        requested_at datetime(6),
        qr_token varchar(40),
        primary key (id)
    ) engine=InnoDB;

    create table attendances (
        id bigint not null auto_increment,
        post_id bigint not null,
        user_id bigint not null,
        status enum ('EXCUSED','LATE','NO_SHOW','PRESENT') not null,
        primary key (id)
    ) engine=InnoDB;

    create table blocks (
        blocked_at datetime(6) not null,
        blocked_id bigint not null,
        blocker_id bigint not null,
        id bigint not null auto_increment,
        primary key (id)
    ) engine=InnoDB;

    create table club_alliance_requests (
        created_at datetime(6) not null,
        expires_at datetime(6) not null,
        from_club_id bigint not null,
        id bigint not null auto_increment,
        to_club_id bigint not null,
        pending_pair varchar(41),
        status enum ('ACCEPTED','EXPIRED','PENDING','REJECTED') not null,
        primary key (id)
    ) engine=InnoDB;

    create table club_alliances (
        allied_at datetime(6) not null,
        club_a_id bigint not null,
        club_b_id bigint not null,
        id bigint not null auto_increment,
        primary key (id)
    ) engine=InnoDB;

    create table club_join_requests (
        club_id bigint not null,
        created_at datetime(6) not null,
        expires_at datetime(6) not null,
        id bigint not null auto_increment,
        pending_user_id bigint,
        user_id bigint not null,
        status enum ('APPROVED','CANCELLED','EXPIRED','PENDING','REJECTED') not null,
        primary key (id)
    ) engine=InnoDB;

    create table club_kicked_members (
        club_id bigint not null,
        id bigint not null auto_increment,
        kicked_at datetime(6) not null,
        user_id bigint not null,
        primary key (id)
    ) engine=InnoDB;

    create table club_members (
        club_id bigint not null,
        id bigint not null auto_increment,
        joined_at datetime(6) not null,
        user_id bigint not null,
        role enum ('LEADER','MEMBER','STAFF') not null,
        primary key (id)
    ) engine=InnoDB;

    create table clubs (
        capacity integer not null,
        member_count integer not null,
        region varchar(5) not null,
        created_at datetime(6) not null,
        id bigint not null auto_increment,
        name varchar(20) not null,
        name_key varchar(20) not null,
        sport_other varchar(20),
        description varchar(150),
        image_url varchar(500),
        join_type enum ('APPROVAL','INSTANT') not null,
        sport enum ('BADMINTON','BASEBALL','BASKETBALL','BOWLING','CLIMBING','CYCLING','FITNESS','FUTSAL','HIKING','OTHER','RUNNING','SOCCER','SWIMMING','TABLE_TENNIS','TENNIS','VOLLEYBALL') not null,
        primary key (id)
    ) engine=InnoDB;

    create table flagged_contents (
        flagged_at datetime(6) not null,
        id bigint not null auto_increment,
        strike_id bigint not null,
        categories varchar(60) not null,
        content varchar(2000) not null,
        source enum ('COMMENT','GROUP_CHAT') not null,
        primary key (id)
    ) engine=InnoDB;

    create table follows (
        followed_at datetime(6) not null,
        followee_id bigint not null,
        follower_id bigint not null,
        id bigint not null auto_increment,
        primary key (id)
    ) engine=InnoDB;

    create table game_reviews (
        performance integer,
        id bigint not null auto_increment,
        post_id bigint not null,
        reviewer_id bigint not null,
        target_id bigint not null,
        comment varchar(100),
        level_comparison enum ('HIGHER','LOWER','SAME'),
        primary key (id)
    ) engine=InnoDB;

    create table host_absent_reports (
        id bigint not null auto_increment,
        post_id bigint not null,
        user_id bigint not null,
        primary key (id)
    ) engine=InnoDB;

    create table moderated_messages (
        checked_at datetime(6) not null,
        message_id bigint not null,
        categories varchar(60) not null,
        primary key (message_id)
    ) engine=InnoDB;

    create table moderation_strikes (
        strike_count integer not null,
        flagged_at datetime(6) not null,
        id bigint not null auto_increment,
        timeout_until datetime(6),
        user_id bigint not null,
        primary key (id)
    ) engine=InnoDB;

    create table mvp_votes (
        id bigint not null auto_increment,
        post_id bigint not null,
        target_id bigint not null,
        voter_id bigint not null,
        primary key (id)
    ) engine=InnoDB;

    create table notification_settings (
        alliance bit not null,
        auto_promotion_sent bit not null,
        chat_banner bit not null,
        club_join_request bit not null,
        club_join_result bit not null,
        club_promotion bit not null,
        game_review bit not null,
        message_request bit not null,
        own_level_changed bit not null,
        participation_cancelled bit not null,
        post_cancelled bit not null,
        post_closed bit not null,
        post_shortage bit not null,
        promoted_post bit not null,
        timeout_release bit not null,
        video_analysis bit not null,
        user_id bigint not null,
        primary key (user_id)
    ) engine=InnoDB;

    create table notifications (
        ai_generated bit not null,
        is_read bit not null,
        analysis_id bigint,
        club_id bigint,
        created_at datetime(6) not null,
        id bigint not null auto_increment,
        post_id bigint,
        request_id bigint,
        user_id bigint not null,
        title varchar(50) not null,
        body varchar(255) not null,
        type enum ('ALLIANCE_ACCEPTED','ALLIANCE_ENDED','ALLIANCE_REQUESTED','ATTENDANCE_NO_SHOW','ATTENDANCE_REQUESTED','CLUB_JOIN_APPROVED','CLUB_JOIN_REJECTED','CLUB_JOIN_REQUESTED','CLUB_KICKED','CLUB_PROMOTED','CLUB_ROLE_CHANGED','MESSAGE_REQUEST_ACCEPTED','MESSAGE_REQUEST_RECEIVED','MODERATION_WARNED','MVP_SELECTED','OWN_LEVEL_CHANGED','PARTICIPATION_CANCELLED','PARTICIPATION_CONFIRMED','POST_CANCELLED','POST_CLOSED','POST_SHORTAGE','PROMOTED_POST','PROMOTION_SENT','REVIEW_OPENED','SCHEDULE_CHANGED','TIMEOUT_RELEASE_DECIDED','TIMEOUT_RELEASE_REQUESTED','USER_TIMED_OUT','VIDEO_ANALYSIS_FINISHED') not null,
        primary key (id)
    ) engine=InnoDB;

    create table outbox_event (
        attempts integer not null,
        created_at datetime(6) not null,
        id bigint not null auto_increment,
        next_attempt_at datetime(6) not null,
        published_at datetime(6),
        event_id varchar(36) not null,
        type varchar(50) not null,
        message varchar(4000) not null,
        status enum ('FAILED','PENDING','PUBLISHED') not null,
        primary key (id)
    ) engine=InnoDB;

    create table own_level_games (
        applied_at datetime(6) not null,
        post_id bigint not null,
        primary key (post_id)
    ) engine=InnoDB;

    create table own_levels (
        recent varchar(5) not null,
        id bigint not null auto_increment,
        user_id bigint not null,
        level enum ('ADVANCED','BEGINNER','ENTRY','INTERMEDIATE') not null,
        sport enum ('BADMINTON','BASEBALL','BASKETBALL','BOWLING','CLIMBING','CYCLING','FITNESS','FUTSAL','HIKING','OTHER','RUNNING','SOCCER','SWIMMING','TABLE_TENNIS','TENNIS','VOLLEYBALL') not null,
        primary key (id)
    ) engine=InnoDB;

    create table participations (
        cancelled_at datetime(6),
        confirmed_user_id bigint,
        created_at datetime(6) not null,
        id bigint not null auto_increment,
        post_id bigint not null,
        user_id bigint not null,
        status enum ('CANCELLED','CONFIRMED') not null,
        primary key (id)
    ) engine=InnoDB;

    create table post_images (
        sort_order integer not null,
        post_id bigint not null,
        image_url varchar(500) not null,
        primary key (sort_order, post_id),
        check ((sort_order>=0))
    ) engine=InnoDB;

    create table posts (
        age_max integer,
        age_min integer,
        attendance_rate_min integer,
        capacity integer not null,
        confirmed_count integer not null,
        deadline_custom bit not null,
        latitude float(53),
        longitude float(53),
        shortage_done bit default 0 not null,
        start_hour integer not null,
        region varchar(5) not null,
        author_id bigint not null,
        club_id bigint,
        created_at datetime(6) not null,
        deadline_at datetime(6) not null,
        end_at datetime(6) not null,
        id bigint not null auto_increment,
        shortage_check_at datetime(6),
        start_at datetime(6) not null,
        sport_other varchar(20),
        title varchar(40) not null,
        place varchar(100) not null,
        description varchar(1000) not null,
        closed_reason enum ('CAPACITY','DEADLINE'),
        join_scope enum ('ANYONE','MEMBERS_ONLY'),
        level_basis enum ('OWN_LEVEL','SELF') default 'SELF' not null,
        level_max enum ('ADVANCED','BEGINNER','ENTRY','INTERMEDIATE'),
        level_min enum ('ADVANCED','BEGINNER','ENTRY','INTERMEDIATE'),
        required_gender enum ('FEMALE','MALE'),
        sport enum ('BADMINTON','BASEBALL','BASKETBALL','BOWLING','CLIMBING','CYCLING','FITNESS','FUTSAL','HIKING','OTHER','RUNNING','SOCCER','SWIMMING','TABLE_TENNIS','TENNIS','VOLLEYBALL') not null,
        status enum ('CANCELLED','CLOSED','ENDED','OPEN') not null,
        primary key (id)
    ) engine=InnoDB;

    create table promotion_plans (
        auto_enabled bit not null,
        draft_ai_generated bit not null,
        post_id bigint not null,
        draft_message varchar(200),
        primary key (post_id)
    ) engine=InnoDB;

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

    create table timeout_release_requests (
        club_id bigint not null,
        created_at datetime(6) not null,
        id bigint not null auto_increment,
        strike_id bigint not null,
        timeout_until datetime(6) not null,
        user_id bigint not null,
        message varchar(200) not null,
        status enum ('EXPIRED','KEPT','PENDING','RELEASED') not null,
        primary key (id)
    ) engine=InnoDB;

    create table user_preferred_times (
        display_order integer not null,
        user_id bigint not null,
        preferred_time enum ('WEEKDAY_AFTERNOON','WEEKDAY_EVENING','WEEKDAY_MORNING','WEEKDAY_NIGHT','WEEKEND_AFTERNOON','WEEKEND_EVENING','WEEKEND_MORNING','WEEKEND_NIGHT') not null,
        primary key (display_order, user_id),
        check ((display_order>=0))
    ) engine=InnoDB;

    create table user_regions (
        display_order integer not null,
        region varchar(5) not null,
        user_id bigint not null,
        primary key (display_order, user_id),
        check ((display_order>=0))
    ) engine=InnoDB;

    create table user_sports (
        display_order integer not null,
        user_id bigint not null,
        sport_other varchar(20),
        sport enum ('BADMINTON','BASEBALL','BASKETBALL','BOWLING','CLIMBING','CYCLING','FITNESS','FUTSAL','HIKING','OTHER','RUNNING','SOCCER','SWIMMING','TABLE_TENNIS','TENNIS','VOLLEYBALL') not null,
        sport_level enum ('ADVANCED','BEGINNER','ENTRY','INTERMEDIATE') not null,
        primary key (display_order, user_id),
        check ((display_order>=0))
    ) engine=InnoDB;

    create table users (
        age_public bit not null,
        birth_date date,
        gender_public bit not null,
        region_public bit not null,
        created_at datetime(6) not null,
        id bigint not null auto_increment,
        nickname varchar(12) not null,
        nickname_key varchar(12) not null,
        bio varchar(150),
        password_hash varchar(255) not null,
        profile_image_url varchar(255),
        gender enum ('FEMALE','MALE'),
        primary key (id)
    ) engine=InnoDB;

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

    create index idx_activities_user_id_id 
       on activities (user_id, id);

    create index idx_activities_post_id 
       on activities (post_id);

    alter table attendance_sheets 
       add constraint uk_attendance_sheets_post unique (post_id);

    create index idx_attendances_user 
       on attendances (user_id);

    alter table attendances 
       add constraint uk_attendances_post_user unique (post_id, user_id);

    create index idx_blocks_blocker_id_id 
       on blocks (blocker_id, id);

    alter table blocks 
       add constraint uk_blocks_blocker_blocked unique (blocker_id, blocked_id);

    create index idx_club_alliance_requests_to 
       on club_alliance_requests (to_club_id, status);

    create index idx_club_alliance_requests_from 
       on club_alliance_requests (from_club_id);

    alter table club_alliance_requests 
       add constraint uk_club_alliance_requests_pending_pair unique (pending_pair);

    create index idx_club_alliances_club_b 
       on club_alliances (club_b_id);

    alter table club_alliances 
       add constraint uk_club_alliances_clubs unique (club_a_id, club_b_id);

    create index idx_club_join_requests_status_expires 
       on club_join_requests (status, expires_at);

    create index idx_club_join_requests_pending_user 
       on club_join_requests (pending_user_id);

    alter table club_join_requests 
       add constraint uk_club_join_requests_club_pending_user unique (club_id, pending_user_id);

    create index idx_club_kicked_members_user 
       on club_kicked_members (user_id);

    alter table club_kicked_members 
       add constraint uk_club_kicked_members_club_user unique (club_id, user_id);

    create index idx_club_members_user 
       on club_members (user_id);

    alter table club_members 
       add constraint uk_club_members_club_user unique (club_id, user_id);

    alter table clubs 
       add constraint uk_clubs_name_key unique (name_key);

    create index idx_flagged_contents_strike 
       on flagged_contents (strike_id);

    create index idx_flagged_contents_flagged_at 
       on flagged_contents (flagged_at);

    create index idx_follows_followee_id_id 
       on follows (followee_id, id);

    create index idx_follows_follower_id_id 
       on follows (follower_id, id);

    alter table follows 
       add constraint uk_follows_follower_followee unique (follower_id, followee_id);

    create index idx_game_reviews_target 
       on game_reviews (target_id);

    alter table game_reviews 
       add constraint uk_game_reviews_post_reviewer_target unique (post_id, reviewer_id, target_id);

    alter table host_absent_reports 
       add constraint uk_host_absent_reports_post_user unique (post_id, user_id);

    create index idx_moderated_messages_checked_at 
       on moderated_messages (checked_at);

    create index idx_moderation_strikes_user 
       on moderation_strikes (user_id);

    create index idx_mvp_votes_target 
       on mvp_votes (target_id);

    alter table mvp_votes 
       add constraint uk_mvp_votes_post_voter unique (post_id, voter_id);

    create index idx_notifications_user_id_id 
       on notifications (user_id, id);

    create index idx_notifications_user_read 
       on notifications (user_id, is_read);

    create index idx_notifications_user_type_created 
       on notifications (user_id, type, created_at);

    create index idx_outbox_status_next 
       on outbox_event (status, next_attempt_at);

    alter table outbox_event 
       add constraint UKc7pmgf9c7t5nt657in8sec87v unique (event_id);

    alter table own_levels 
       add constraint uk_own_levels_user_sport unique (user_id, sport);

    create index idx_participations_post_user 
       on participations (post_id, user_id);

    alter table participations 
       add constraint uk_participations_post_confirmed_user unique (post_id, confirmed_user_id);

    create index idx_posts_status_start 
       on posts (status, start_at);

    create index idx_posts_status_created 
       on posts (status, created_at);

    create index idx_posts_status_deadline 
       on posts (status, deadline_at);

    create index idx_posts_author_start 
       on posts (author_id, start_at);

    create index idx_posts_club_status 
       on posts (club_id, status);

    create index idx_timeout_release_requests_club 
       on timeout_release_requests (club_id, status);

    create index idx_timeout_release_requests_user 
       on timeout_release_requests (user_id, status);

    alter table timeout_release_requests 
       add constraint uk_timeout_release_requests_strike_club unique (strike_id, club_id);

    create index idx_user_regions_region_user 
       on user_regions (region, user_id);

    alter table users 
       add constraint uk_users_nickname_key unique (nickname_key);

    create index idx_video_analyses_user_motion 
       on video_analyses (user_id, motion, status, id);

    create index idx_video_analyses_status_created 
       on video_analyses (status, created_at);

    alter table blocks 
       add constraint FKjcracc6rem4ddb6gtkaxhfsvu 
       foreign key (blocked_id) 
       references users (id);

    alter table blocks 
       add constraint FKl05bxnwmimx5n5tsgrgnguvu6 
       foreign key (blocker_id) 
       references users (id);

    alter table follows 
       add constraint FKeo7hqi2bt2vdwk6mpu0w2ihyb 
       foreign key (followee_id) 
       references users (id);

    alter table follows 
       add constraint FKqnkw0cwwh6572nyhvdjqlr163 
       foreign key (follower_id) 
       references users (id);

    alter table post_images 
       add constraint FKo1i5va2d8de9mwq727vxh0s05 
       foreign key (post_id) 
       references posts (id);

    alter table user_preferred_times 
       add constraint FK9p9o7vgwanlisymjo53t2s76o 
       foreign key (user_id) 
       references users (id);

    alter table user_regions 
       add constraint FKmtfgfn1s2lfkpgicunq4sw80c 
       foreign key (user_id) 
       references users (id);

    alter table user_sports 
       add constraint FKmld8kvvh08uhb0jn8ns051ixm 
       foreign key (user_id) 
       references users (id);
