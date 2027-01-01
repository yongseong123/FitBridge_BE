package com.fitbridge.api.rules;

/** 저장할 수 있는 규칙의 종류. 앞의 셋은 같은 이름의 질문에 대한 답이다. */
public enum RuleType {
    SLASH_MEANING,
    NUMBER_ORDER,
    /** 처음 보는 이름이 새 종목인지, 앞 종목의 세트에 붙인 말인지 */
    NEW_EXERCISE,
    /** 종목 별칭 */
    EXERCISE_ALIAS,
    /** 종목의 부위. 통계에서만 쓰고 메모의 해석은 바꾸지 않는다 */
    EXERCISE_BODY_PART;

    /** 표기의 뜻이 아니라 종목에 붙인 규칙인지 */
    boolean isForExercise() {
        return this == EXERCISE_ALIAS || this == EXERCISE_BODY_PART;
    }
}
