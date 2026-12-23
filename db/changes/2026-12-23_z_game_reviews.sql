-- 2026-12-23 활약 평가와 MVP 투표 (이슈 #138, PRD v2 BR-58~64). 이미 쓰고 있는 DB에 한 번 실행한다. 빈 DB는 db/schema.sql만 실행하면 된다.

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

    create table mvp_votes (
        id bigint not null auto_increment,
        post_id bigint not null,
        target_id bigint not null,
        voter_id bigint not null,
        primary key (id)
    ) engine=InnoDB;

    create index idx_game_reviews_target 
       on game_reviews (target_id);

    alter table game_reviews 
       add constraint uk_game_reviews_post_reviewer_target unique (post_id, reviewer_id, target_id);

    create index idx_mvp_votes_target 
       on mvp_votes (target_id);

    alter table mvp_votes 
       add constraint uk_mvp_votes_post_voter unique (post_id, voter_id);
