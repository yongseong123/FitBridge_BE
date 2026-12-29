package com.fitbridge.parser;

/** 메모 한 줄의 종류. */
public enum LineKind {
    DATE,
    EXERCISE,
    SET,
    PLAN,
    TOTAL,
    REST,
    NOTE,
    /** 너무 길어 종류를 구분하지 않은 줄 */
    UNKNOWN
}
