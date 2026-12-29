-- 이름과 규칙은 대소문자와 표기를 구분해 비교한다. (utf8mb4_0900_as_cs)
-- 시각은 모두 UTC로 저장한다.

-- 사용자. Google이 준 식별자와 표시 이름만 보관한다.
create table users (
    id             bigint       not null auto_increment primary key,
    google_subject varchar(255) character set ascii collate ascii_bin not null,
    display_name   varchar(100) not null,
    created_at     datetime(6)  not null default (utc_timestamp(6)),
    unique key users_google_subject_uk (google_subject)
) default character set utf8mb4 collate utf8mb4_0900_as_cs;

-- 로그인 유지용 갱신 토큰. 토큰 원문 대신 SHA-256 해시(16진수)만 보관한다.
create table refresh_tokens (
    id         bigint      not null auto_increment primary key,
    user_id    bigint      not null,
    token_hash varchar(64) character set ascii collate ascii_bin not null,
    expires_at datetime(6) not null,
    created_at datetime(6) not null default (utc_timestamp(6)),
    unique key refresh_tokens_hash_uk (token_hash),
    constraint refresh_tokens_user_fk foreign key (user_id) references users (id) on delete cascade,
    constraint refresh_tokens_hash_ck check (length(token_hash) = 64)
) default character set utf8mb4 collate utf8mb4_0900_as_cs;

-- 사용자가 저장한 해석 규칙과 종목 별칭
create table user_rules (
    id         bigint       not null auto_increment primary key,
    user_id    bigint       not null,
    rule_type  varchar(20)  not null,
    scope_key  varchar(255) not null,
    choice     varchar(255) not null,
    version    int          not null default 0,
    created_at datetime(6)  not null default (utc_timestamp(6)),
    updated_at datetime(6)  not null default (utc_timestamp(6)),
    unique key user_rules_scope_uk (user_id, rule_type, scope_key),
    constraint user_rules_user_fk foreign key (user_id) references users (id) on delete cascade,
    constraint user_rules_type_ck check (rule_type in
        ('SLASH_MEANING', 'NUMBER_ORDER', 'MISSING_UNIT', 'WEIGHT_BASIS', 'EXERCISE_ALIAS'))
) default character set utf8mb4 collate utf8mb4_0900_as_cs;

-- 승인해서 저장한 가져오기 한 번. 메모 원문은 넣지 않는다.
create table import_batches (
    id             bigint      not null auto_increment primary key,
    user_id        bigint      not null,
    request_id     binary(16)  not null,
    request_hash   varchar(64) character set ascii collate ascii_bin not null,
    parser_version varchar(20) not null,
    applied_rules  json        not null default (json_array()),
    status         varchar(10) not null default 'COMPLETED',
    created_at     datetime(6) not null default (utc_timestamp(6)),
    undone_at      datetime(6),
    unique key import_batches_request_uk (user_id, request_id),
    key import_batches_user_created_idx (user_id, created_at desc),
    constraint import_batches_user_fk foreign key (user_id) references users (id) on delete cascade,
    constraint import_batches_hash_ck check (length(request_hash) = 64),
    constraint import_batches_status_ck check (status in ('COMPLETED', 'UNDONE')),
    constraint import_batches_undone_ck check ((status = 'UNDONE') = (undone_at is not null))
) default character set utf8mb4 collate utf8mb4_0900_as_cs;

-- 하루 중 한 번의 운동. 같은 날 두 번 운동하면 sequence_no가 2가 된다.
create table workout_sessions (
    id           bigint      not null auto_increment primary key,
    user_id      bigint      not null,
    workout_date date        not null,
    sequence_no  smallint    not null default 1,
    version      int         not null default 0,
    created_at   datetime(6) not null default (utc_timestamp(6)),
    updated_at   datetime(6) not null default (utc_timestamp(6)),
    unique key workout_sessions_day_uk (user_id, workout_date, sequence_no),
    constraint workout_sessions_user_fk foreign key (user_id) references users (id) on delete cascade,
    constraint workout_sessions_sequence_ck check (sequence_no >= 1)
) default character set utf8mb4 collate utf8mb4_0900_as_cs;

-- 이름의 길이는 메모 한 줄의 상한(500자)에 맞춘다.
create table exercise_entries (
    id            bigint       not null auto_increment primary key,
    session_id    bigint       not null,
    position      smallint     not null,
    original_name varchar(500) not null,
    standard_name varchar(255),
    equipment     varchar(100),
    variation     varchar(100),
    unique key exercise_entries_position_uk (session_id, position),
    constraint exercise_entries_session_fk foreign key (session_id) references workout_sessions (id) on delete cascade,
    constraint exercise_entries_position_ck check (position >= 1)
) default character set utf8mb4 collate utf8mb4_0900_as_cs;

create table workout_sets (
    id                bigint      not null auto_increment primary key,
    exercise_entry_id bigint      not null,
    position          smallint    not null,
    outcome           varchar(10) not null,
    reps              int,
    duration_seconds  int,
    weight_value      decimal(7, 3),
    weight_unit       varchar(2),
    weight_basis      varchar(10),
    warmup            boolean     not null default false,
    unique key workout_sets_position_uk (exercise_entry_id, position),
    constraint workout_sets_entry_fk foreign key (exercise_entry_id) references exercise_entries (id) on delete cascade,
    constraint workout_sets_position_ck check (position >= 1),
    constraint workout_sets_outcome_ck check (outcome in ('SUCCESS', 'FAILURE', 'UNKNOWN')),
    constraint workout_sets_reps_ck check (reps >= 0),
    constraint workout_sets_duration_ck check (duration_seconds > 0),
    constraint workout_sets_weight_ck check (weight_value >= 0),
    constraint workout_sets_unit_ck check (weight_unit in ('KG', 'LB')),
    constraint workout_sets_basis_ck check (weight_basis in ('TOTAL', 'PER_SIDE', 'UNKNOWN')),
    -- 횟수와 시간 중 하나는 있어야 한다. 중량만 적힌 줄은 저장하지 않는다.
    constraint workout_sets_amount_ck check (reps is not null or duration_seconds is not null),
    -- 중량, 단위, 기준은 함께 있거나 함께 없어야 한다.
    constraint workout_sets_weight_group_ck check (
        (weight_value is null) = (weight_unit is null) and (weight_unit is null) = (weight_basis is null))
) default character set utf8mb4 collate utf8mb4_0900_as_cs;

-- 가져오기가 만든 변경. 가져오기 취소와 재전송 응답에 쓴다.
create table import_changes (
    id               bigint      not null auto_increment primary key,
    import_batch_id  bigint      not null,
    session_id       bigint,
    change_type      varchar(10) not null,
    source_key       varchar(60) not null,
    previous_session json,
    unique key import_changes_source_uk (import_batch_id, source_key),
    constraint import_changes_batch_fk foreign key (import_batch_id) references import_batches (id) on delete cascade,
    constraint import_changes_session_fk foreign key (session_id) references workout_sessions (id) on delete set null,
    constraint import_changes_type_ck check (change_type in ('CREATED', 'UPDATED')),
    constraint import_changes_previous_ck check ((change_type = 'UPDATED') = (previous_session is not null))
) default character set utf8mb4 collate utf8mb4_0900_as_cs;
