-- 러닝처럼 거리로 적은 세트를 저장하고, 사용자가 종목의 부위를 정할 수 있게 한다.

alter table workout_sets
    add column distance_meters int after duration_seconds,
    add constraint workout_sets_distance_ck check (distance_meters > 0),
    drop check workout_sets_amount_ck;

-- 횟수, 시간, 거리 중 하나는 있어야 한다.
alter table workout_sets
    add constraint workout_sets_amount_ck
        check (reps is not null or duration_seconds is not null or distance_meters is not null);

alter table user_rules
    drop check user_rules_type_ck;

alter table user_rules
    add constraint user_rules_type_ck
        check (rule_type in ('SLASH_MEANING', 'NUMBER_ORDER', 'EXERCISE_ALIAS', 'EXERCISE_BODY_PART'));
