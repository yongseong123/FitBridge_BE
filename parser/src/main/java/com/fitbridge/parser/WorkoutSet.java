package com.fitbridge.parser;

/**
 * 세트 하나.
 *
 * @param lineNumber 근거가 된 원문 줄 번호 (1부터 시작)
 * @param outcome    수행 결과
 * @param reps       반복 횟수. 실패한 세트에서는 시도 횟수
 * @param weight     외부 중량. 메모에 적혀 있지 않으면 {@code null}
 */
public record WorkoutSet(int lineNumber, SetOutcome outcome, int reps, Weight weight) {
}
