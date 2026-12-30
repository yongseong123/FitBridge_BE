package com.fitbridge.parser;

import java.util.List;

/**
 * 한 세션에서 수행한 종목.
 *
 * @param memoId       이 종목이 적힌 메모. 다른 메모의 기록과 합쳤으면 기록의 메모와 다를 수 있다
 * @param name         메모에 적힌 종목 이름
 * @param standardName 별칭으로 찾은 표준 이름. 모르는 종목이면 {@code null}
 * @param sets         확정된 세트. 확인이 필요한 줄의 세트는 포함하지 않는다
 */
public record Exercise(String memoId, String name, String standardName, List<WorkoutSet> sets) {

    public Exercise {
        sets = List.copyOf(sets);
    }

    /** 이름은 메모에서 그대로 가져온 글이라 뺀다. */
    @Override
    public String toString() {
        return "Exercise[memoId=" + memoId + ", name=(생략), sets=" + sets + "]";
    }
}
