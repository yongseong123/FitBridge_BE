package com.fitbridge.parser;

import java.util.List;

/**
 * 한 세션에서 수행한 종목.
 *
 * @param name 메모에 적힌 종목 이름
 * @param sets 확정된 세트. 확인이 필요한 줄의 세트는 포함하지 않는다
 */
public record Exercise(String name, List<WorkoutSet> sets) {

    public Exercise {
        sets = List.copyOf(sets);
    }
}
