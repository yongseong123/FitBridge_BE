package com.fitbridge.api.rules;

/** 저장할 수 있는 규칙의 종류. 앞의 둘은 같은 이름의 질문에 대한 답이다. */
public enum RuleType {
    SLASH_MEANING,
    NUMBER_ORDER,
    /** 종목 별칭 */
    EXERCISE_ALIAS
}
