package com.fitbridge.parser;

/** 세트의 값을 확정한 근거. 여러 근거를 함께 썼으면 가장 약한 근거를 남긴다. 강한 순서로 적는다. */
public enum ResolvedBy {
    /** 줄에 직접 적힌 값과 단위 */
    EXPLICIT,
    /** 같은 종목에서 이어받은 중량이나 단위 */
    GROUP,
    /** 이번에 사용자가 고른 답 */
    ANSWER,
    /** 사용자가 저장해 둔 규칙 */
    USER_RULE,
    /** 단위가 어디에도 없어 기본 단위인 kg으로 봄 */
    DEFAULT;

    /** 둘 중 약한 근거 */
    ResolvedBy weaker(ResolvedBy other) {
        return compareTo(other) >= 0 ? this : other;
    }
}
