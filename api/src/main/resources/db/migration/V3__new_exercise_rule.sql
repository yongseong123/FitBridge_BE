-- 처음 보는 이름이 새 종목인지 앞 종목의 세트인지 답한 것을 기억할 수 있게 한다.

alter table user_rules
    drop check user_rules_type_ck;

alter table user_rules
    add constraint user_rules_type_ck
        check (rule_type in ('SLASH_MEANING', 'NUMBER_ORDER', 'NEW_EXERCISE', 'EXERCISE_ALIAS', 'EXERCISE_BODY_PART'));
