package com.fitbridge.parser;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * 확정된 운동 기록의 합계. 워밍업 세트도 포함한다.
 *
 * @param workoutDays        운동한 날의 수
 * @param successfulSets     성공한 세트 수
 * @param successfulReps     성공한 세트의 반복 합계
 * @param failedAttempts     실패한 시도 수
 * @param volumeKg           성공한 세트의 중량 × 반복 합계. 소수 첫째 자리까지 반올림
 * @param warmupSets         합계에 포함된 성공 세트 중 워밍업 세트 수
 * @param setsWithoutVolume  중량이나 횟수가 없어 볼륨에서 제외한 성공 세트 수
 * @param unknownOutcomeSets 결과를 알 수 없어 합계에서 제외한 세트 수
 */
public record WorkoutSummary(
        int workoutDays,
        int successfulSets,
        int successfulReps,
        int failedAttempts,
        BigDecimal volumeKg,
        int warmupSets,
        int setsWithoutVolume,
        int unknownOutcomeSets) {

    public static WorkoutSummary of(List<WorkoutSession> sessions) {
        List<WorkoutSet> sets = sessions.stream()
                .flatMap(session -> session.exercises().stream())
                .flatMap(exercise -> exercise.sets().stream())
                .toList();
        List<WorkoutSet> successes = sets.stream().filter(set -> set.outcome() == SetOutcome.SUCCESS).toList();
        List<WorkoutSet> withVolume = successes.stream()
                .filter(set -> set.weight() != null && set.reps() != null)
                .toList();
        BigDecimal volume = withVolume.stream()
                .map(set -> set.weight().inKg().multiply(BigDecimal.valueOf(set.reps())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        return new WorkoutSummary(
                (int) sessions.stream().map(WorkoutSession::date).distinct().count(),
                successes.size(),
                successes.stream().filter(set -> set.reps() != null).mapToInt(WorkoutSet::reps).sum(),
                count(sets, SetOutcome.FAILURE),
                volume.setScale(1, RoundingMode.HALF_UP),
                (int) successes.stream().filter(WorkoutSet::warmup).count(),
                successes.size() - withVolume.size(),
                count(sets, SetOutcome.UNKNOWN));
    }

    private static int count(List<WorkoutSet> sets, SetOutcome outcome) {
        return (int) sets.stream().filter(set -> set.outcome() == outcome).count();
    }
}
