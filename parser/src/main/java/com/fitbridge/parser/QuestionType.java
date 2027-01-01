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
    /** {@code 26.12.21}의 순서 */
    DATE_ORDER(ReasonCode.DATE_ORDER),
    /** {@code 21일 월요일}처럼 월이 없는 날짜 */
    MISSING_MONTH(ReasonCode.MISSING_MONTH),
    /** {@code 1세트}, {@code 2세트}가 순번인지 세트 수인지 */
    SET_NUMBER(ReasonCode.SET_NUMBER),
    /** {@code 마지막 8회}가 앞에 적은 세트에 들어 있는지 */
    LAST_SET(ReasonCode.LAST_SET),
    /** 다른 종목 아래에 나온 처음 보는 이름이 새 종목인지 */
    NEW_EXERCISE(ReasonCode.NEW_EXERCISE),
    /** {@code 1:30}이 분과 초인지 시간과 분인지 */
    TIME_FORMAT(ReasonCode.TIME_FORMAT),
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
