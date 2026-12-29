package com.fitbridge.parser;

/**
 * 세트 하나.
 *
 * @param lineNumber      근거가 된 원문 줄 번호 (1부터 시작)
 * @param outcome         수행 결과
 * @param reps            반복 횟수. 실패한 세트에서는 시도 횟수. 시간으로 하는 운동이면 {@code null}
 * @param durationSeconds 운동 시간(초). 횟수로 하는 운동이면 {@code null}
 * @param weight          외부 중량. 메모에 적혀 있지 않으면 {@code null}
 * @param warmup          워밍업 표시가 있는 세트. 합계에는 포함한다
 * @param resolvedBy      값을 확정한 근거
 */
public record WorkoutSet(
        int lineNumber,
        SetOutcome outcome,
        Integer reps,
        Integer durationSeconds,
        Weight weight,
        boolean warmup,
        ResolvedBy resolvedBy) {
}
