-- 저장한 기록을 화면에서 직접 고치고 지울 수 있게 한다. 가져오기처럼 이력에 남기고 되돌린다.

-- 메모를 해석하지 않은 변경에는 해석기 버전이 없다.
alter table import_batches
    add column kind varchar(10) not null default 'IMPORT' after user_id,
    modify column parser_version varchar(20),
    add constraint import_batches_kind_ck check (kind in ('IMPORT', 'EDIT', 'DELETE')),
    add constraint import_batches_parser_ck check ((kind = 'IMPORT') = (parser_version is not null));

-- 지운 기록을 되돌리면 같은 번호로 다시 만든다. 그사이에도 어느 기록의 변경인지 알 수 있게 번호를 비우지 않는다.
-- 외래 키를 지워도 session_id의 인덱스는 남는다.
alter table import_changes
    drop foreign key import_changes_session_fk,
    drop check import_changes_type_ck,
    drop check import_changes_previous_ck;

-- DELETED의 previous_session에는 지우기 전 내용과 함께 회차와 버전을 넣는다.
alter table import_changes
    add constraint import_changes_type_ck check (change_type in ('CREATED', 'UPDATED', 'DELETED')),
    add constraint import_changes_previous_ck
        check ((change_type in ('UPDATED', 'DELETED')) = (previous_session is not null));
