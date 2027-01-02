package com.fitbridge.api.workouts;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.fitbridge.parser.SetOutcome;
import com.fitbridge.parser.Weight;

/**
 * 통계에 필요한 열만 담은 세트 한 줄. 종목이 없는 기록이나 세트가 없는 종목이면 그 뒤의 값이 비어 있다.
 *
 * @param outcome 세트가 없으면 {@code null}
 */
record SavedSetRow(
        long sessionId, LocalDate date, int sequence, Long exerciseId, String originalName, String standardName,
        SetOutcome outcome, Integer reps, Integer durationSeconds, Integer distanceMeters,
        BigDecimal weightValue, Weight.Unit weightUnit, Boolean warmup) {

    SetContent content() {
        return new SetContent(outcome, reps, durationSeconds, distanceMeters, weightValue, weightUnit, warmup);
    }
}
