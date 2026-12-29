package com.fitbridge.parser;

import java.util.Set;

/** 운동 메모를 운동 기록으로 변환한다. */
public final class WorkoutMemoParser {

    /**
     * @param memo           메모 원문
     * @param confirmedRules 사용자가 확인한 표기 규칙. 확인하지 않은 모호한 표기는 확정하지 않는다
     */
    public ParsedMemo parse(String memo, Set<NotationRule> confirmedRules) {
        throw new UnsupportedOperationException("메모 변환은 아직 구현하지 않았습니다.");
    }
}
