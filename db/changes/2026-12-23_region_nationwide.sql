-- 2026-12-23 서비스 지역을 광주 5개 구에서 전국으로 넓힌다 (PRD BR-17, 이슈 #72). 모집글, 활동 지역, 클럽의 region을 바꾼다.
-- 이미 쓰는 DB에 한 번 실행한다. 빈 DB는 db/schema.sql만 실행하면 된다.
-- 지역 값을 enum(BUK_GU 등)에서 시·군·구 행정 코드 5자리 문자열로 바꾼다 (행정동 경계 2026-10-01 기준).
-- 옛 값은 통합특별시(12) 안의 광주 5개 구 코드로 옮긴다: 동구 12210, 서구 12240, 남구 12270, 북구 12300, 광산구 12330.
-- 옛 enum 이름(최대 11자)이 들어가도록 먼저 넓게 바꾼 뒤 값을 옮기고 5자리로 줄인다.
-- 전에는 enum 칼럼이라 이 5개 말고 다른 값은 들어 있을 수 없다. 혹시 남으면 5자보다 긴 값은 마지막 modify가 실패하고(엄격 모드),
-- 짧은 값은 통과해도 앱이 읽을 때 실패한다. 실행 뒤 아래로 확인한다 (0줄이어야 한다):
--   select region, count(*) from posts where region not regexp '^[0-9]{5}$' group by region;
--   select region, count(*) from user_regions where region not regexp '^[0-9]{5}$' group by region;
--   select region, count(*) from clubs where region not regexp '^[0-9]{5}$' group by region;
-- 이 변경 뒤에는 옛 서버 이미지(enum Region)가 DB를 읽지 못한다. 배포가 실패해 옛 이미지로 돌아가면 DB도 되돌린다 (맨 아래 주석).

    alter table posts
       modify column region varchar(20) not null;

    update posts set region = case region
        when 'DONG_GU' then '12210'
        when 'SEO_GU' then '12240'
        when 'NAM_GU' then '12270'
        when 'BUK_GU' then '12300'
        when 'GWANGSAN_GU' then '12330'
        else region end;

    alter table posts
       modify column region varchar(5) not null;

    alter table user_regions
       modify column region varchar(20) not null;

    update user_regions set region = case region
        when 'DONG_GU' then '12210'
        when 'SEO_GU' then '12240'
        when 'NAM_GU' then '12270'
        when 'BUK_GU' then '12300'
        when 'GWANGSAN_GU' then '12330'
        else region end;

    alter table user_regions
       modify column region varchar(5) not null;

    -- 클럽(db/changes/2026-12-23_clubs.sql, 이 파일보다 먼저 실행된다)도 같은 enum으로 만들어졌다
    alter table clubs
       modify column region varchar(20) not null;

    update clubs set region = case region
        when 'DONG_GU' then '12210'
        when 'SEO_GU' then '12240'
        when 'NAM_GU' then '12270'
        when 'BUK_GU' then '12300'
        when 'GWANGSAN_GU' then '12330'
        else region end;

    alter table clubs
       modify column region varchar(5) not null;

-- 되돌리기 (옛 이미지로 돌아갈 때만, 손으로 실행한다. 광주 5개 구 밖의 값이 생겼으면 enum으로 못 돌아가니 그 행부터 정리한다):
--   alter table posts modify column region varchar(20) not null;
--   update posts set region = case region when '12210' then 'DONG_GU' when '12240' then 'SEO_GU' when '12270' then 'NAM_GU'
--       when '12300' then 'BUK_GU' when '12330' then 'GWANGSAN_GU' else region end;
--   alter table posts modify column region enum ('BUK_GU','DONG_GU','GWANGSAN_GU','NAM_GU','SEO_GU') not null;
--   user_regions, clubs도 같은 순서로 한다.
