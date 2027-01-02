package com.fitbridge.api.workouts;

import java.math.BigDecimal;

import com.fitbridge.parser.SetOutcome;
import com.fitbridge.parser.Weight;
import com.fitbridge.parser.WorkoutSet;

/** 저장하고 비교하는 세트의 값. 60과 60.0은 같은 중량으로 본다. */
public record SetContent(
        SetOutcome outcome,
        Integer reps,
        Integer durationSeconds,
        Integer distanceMeters,
        BigDecimal weight,
        Weight.Unit unit,
        boolean warmup) {

    public SetContent {
        weight = weight == null ? null : withoutTrailingZeros(weight);
    }

    static SetContent of(WorkoutSet set) {
        Weight weight = set.weight();
        return new SetContent(set.outcome(), set.reps(), set.durationSeconds(), set.distanceMeters(),
                weight == null ? null : weight.value(), weight == null ? null : weight.unit(), set.warmup());
    }

    WorkoutSet toWorkoutSet() {
        return new WorkoutSet(0, outcome, reps, durationSeconds, distanceMeters,
                weight == null ? null : new Weight(weight, unit), warmup, null);
    }

    /** 60.000은 60으로, 100은 1E+2가 아닌 100으로 남긴다. */
    private static BigDecimal withoutTrailingZeros(BigDecimal value) {
        BigDecimal stripped = value.stripTrailingZeros();
        return stripped.scale() < 0 ? stripped.setScale(0) : stripped;
    }
}
