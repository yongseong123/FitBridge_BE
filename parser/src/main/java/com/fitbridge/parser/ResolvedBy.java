package com.fitbridge.parser;

/** 세트의 값을 확정한 근거. 여러 근거를 함께 썼으면 가장 약한 근거를 남긴다. */
public enum ResolvedBy {
    /** 줄에 직접 적힌 값과 단위 */
    EXPLICIT,
    /** 같은 종목에서 이어받은 중량이나 단위 */
    GROUP,
    /** 단위가 어디에도 없어 기본 단위인 kg으로 봄 */
    DEFAULT,
    /** 사용자가 고른 답 */
    ANSWER
}
