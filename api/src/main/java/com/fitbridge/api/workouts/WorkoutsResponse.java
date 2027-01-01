package com.fitbridge.api.workouts;

import java.time.LocalDate;
import java.util.List;

import com.fitbridge.parser.SetOutcome;
import io.swagger.v3.oas.annotations.media.Schema;

/** 저장한 기록. 미리보기와 달리 원문 줄 번호와 해석 근거는 저장하지 않으므로 없다. */
record WorkoutsResponse(List<SavedSessionItem> sessions) {

    static WorkoutsResponse of(List<SavedSession> sessions) {
        return new WorkoutsResponse(sessions.stream().map(SavedSessionItem::of).toList());
    }

    record SavedSessionItem(long sessionId, int version, LocalDate date, int sequence, List<SavedExerciseItem> exercises) {

        static SavedSessionItem of(SavedSession session) {
            return new SavedSessionItem(session.id(), session.version(), session.date(), session.sequence(),
                    session.content().exercises().stream().map(SavedExerciseItem::of).toList());
        }
    }

    record SavedExerciseItem(String name, @Schema(nullable = true) String standardName, List<SavedSetItem> sets) {

        static SavedExerciseItem of(ExerciseContent exercise) {
            return new SavedExerciseItem(exercise.name(), exercise.standardName(),
                    exercise.sets().stream().map(SavedSetItem::of).toList());
        }
    }

    record SavedSetItem(
            SetOutcome outcome,
            @Schema(nullable = true) Integer reps,
            @Schema(nullable = true) Integer durationSeconds,
            @Schema(nullable = true) Integer distanceMeters,
            @Schema(nullable = true) WeightItem weight,
            boolean warmup) {

        static SavedSetItem of(SetContent set) {
            WeightItem weight = set.weight() == null ? null : new WeightItem(set.weight(), set.unit());
            return new SavedSetItem(set.outcome(), set.reps(), set.durationSeconds(), set.distanceMeters(),
                    weight, set.warmup());
        }
    }
}
