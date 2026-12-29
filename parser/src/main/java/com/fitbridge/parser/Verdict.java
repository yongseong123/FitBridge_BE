package com.fitbridge.parser;

/** 메모 한 줄을 어떻게 해석했는지 나타내는 판정. 수행 실패는 판정이 아니라 {@link SetOutcome}으로 구분한다. */
public enum Verdict {
    /** 명확하게 해석됨 */
    READY,
    /** 사용자의 선택이 필요함 */
    REVIEW,
    /** 해석하지 못함 */
    UNPARSED,
    /** 계획·합계·일반 문장이라 실적에서 제외함 */
    EXCLUDED;

    /** 확인하거나 고쳐야 기록에 들어가는 줄인지 */
    public boolean isUnresolved() {
        return this == REVIEW || this == UNPARSED;
    }
}
