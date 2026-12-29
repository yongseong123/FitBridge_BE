package com.fitbridge.parser;

/** 사용자에게 확인받는 질문의 종류. */
public enum QuestionType {
    /** {@code 60 10 3}의 순서 */
    NUMBER_ORDER(ReasonCode.NUMBER_ORDER),
    /** {@code 7/6/5}의 뜻 */
    SLASH_MEANING(ReasonCode.SLASH_MEANING),
    /** 마지막 줄에만 적힌 중량의 적용 범위 */
    TRAILING_WEIGHT(ReasonCode.TRAILING_WEIGHT),
    /** 일부 시도에만 실패 표시가 있을 때 나머지의 결과 */
    REST_OUTCOME(ReasonCode.REST_OUTCOME),
    /** 적힌 세트 수나 합계가 본문과 다름 */
    COUNT_MISMATCH(ReasonCode.COUNT_MISMATCH),
    /** 연도가 없는 날짜 */
    MISSING_YEAR(ReasonCode.MISSING_YEAR),
    /** 같은 날짜가 두 번 나옴 */
    SAME_DAY_SESSION(ReasonCode.SAME_DAY_SESSION);

    private final ReasonCode reason;

    QuestionType(ReasonCode reason) {
        this.reason = reason;
    }

    ReasonCode reason() {
        return reason;
    }
}
