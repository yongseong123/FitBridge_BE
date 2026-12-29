package com.fitbridge.parser;

import java.util.List;

/**
 * 메모 변환 결과.
 *
 * @param sessions 확정된 운동 기록
 * @param lines    빈 줄을 제외한 원문의 모든 줄. 해석하지 못한 줄도 빠뜨리지 않는다
 */
public record ParsedMemo(List<WorkoutSession> sessions, List<MemoLine> lines) {

    public ParsedMemo {
        sessions = List.copyOf(sessions);
        lines = List.copyOf(lines);
    }
}
