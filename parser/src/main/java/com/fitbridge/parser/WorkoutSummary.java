package com.fitbridge.parser;

import java.math.BigDecimal;
import java.util.List;

/**
 * 확정된 운동 기록의 합계.
 *
 * @param workoutDays           운동한 날의 수
 * @param successfulSets        성공한 세트 수
 * @param successfulReps        성공한 세트의 반복 합계
 * @param failedAttempts        실패한 시도 수
 * @param volumeKg              외부 중량이 확인된 성공 세트의 중량 × 반복 합계
 * @param setsWithoutVolume     외부 중량이 없어 볼륨에서 제외한 성공 세트 수
 */
public record WorkoutSummary(
        int workoutDays,
        int successfulSets,
        int successfulReps,
        int failedAttempts,
        BigDecimal volumeKg,
        int setsWithoutVolume) {

    public static WorkoutSummary of(List<WorkoutSession> sessions) {
        throw new UnsupportedOperationException("합계 계산은 아직 구현하지 않았습니다.");
    }
}
