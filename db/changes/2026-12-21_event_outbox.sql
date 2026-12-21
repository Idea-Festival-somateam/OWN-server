-- 2026-12-21 이벤트 Outbox (이슈 #48, PRD 10.2, 13장)
-- 이벤트를 본 작업과 같은 트랜잭션에 저장해 두고, 발행에 실패하거나 받은 구독자가 0이면 같은 eventId로 다시 발행한다.
-- 이미 쓰고 있는 DB에 한 번 실행한다. 빈 DB는 db/schema.sql만 실행하면 된다.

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

    create index idx_outbox_status_next 
       on outbox_event (status, next_attempt_at);

    alter table outbox_event 
       add constraint UKc7pmgf9c7t5nt657in8sec87v unique (event_id);
