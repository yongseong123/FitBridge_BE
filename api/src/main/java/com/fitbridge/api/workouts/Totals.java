package com.fitbridge.api.workouts;

import java.math.BigDecimal;

import com.fitbridge.parser.WorkoutSummary;

/** 합계. 워밍업 세트는 합계에 포함하고 개수를 따로 알린다. */
public record Totals(
        int workoutDays, int successfulSets, int successfulReps, int failedAttempts, BigDecimal volumeKg, int warmupSets) {

    public static Totals of(WorkoutSummary summary) {
        return new Totals(summary.workoutDays(), summary.successfulSets(), summary.successfulReps(),
                summary.failedAttempts(), summary.volumeKg(), summary.warmupSets());
    }
}
