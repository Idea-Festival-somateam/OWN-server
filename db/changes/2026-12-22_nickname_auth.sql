-- 2026-12-22 닉네임·비밀번호 가입으로 변경 (이슈 #120)
-- 이미 쓰는 DB에 한 번 실행한다. 빈 DB는 db/schema.sql만 실행하면 된다.
-- 이메일 칸을 없애고, 가입할 때 받지 않는 성별·생년월일은 비어 있어도 되게 바꾼다.
-- 실행하기 전에 백업한다 (deploy/backup.sh). email 칸은 지우면 되돌릴 수 없다.

    alter table users
       drop index uk_users_email;

    alter table users
       drop column email;

    alter table users
       modify column birth_date date null;

    alter table users
       modify column gender enum ('FEMALE','MALE') null;
