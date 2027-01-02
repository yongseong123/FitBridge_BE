package com.fitbridge.api.imports;

import java.math.BigDecimal;
import java.util.List;

import com.fitbridge.parser.SetOutcome;
import com.fitbridge.parser.Weight;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

/**
 * 저장한 기록 하나를 직접 고친 내용. 보내지 않은 종목은 지운다.
 *
 * <p>메모를 거치지 않고 사용자가 적은 값이므로, 메모에서 읽을 때와 같은 범위인지 여기서 확인한다.
 *
 * @param expectedVersion 고치기 전에 화면에서 본 버전
 * @param exercises       남길 종목. 저장된 순서대로 보낸다
 */
record EditRequest(
        @NotNull(message = "기록의 버전이 필요합니다.") Integer expectedVersion,
        @NotEmpty(message = "종목이 하나는 있어야 합니다. 모두 지우려면 기록을 지워 주세요.")
        List<@NotNull(message = "종목이 비어 있습니다.") @Valid EditedExercise> exercises) {

    /** @param position 저장된 기록에서 몇 번째 종목인지. 1부터 센다. 이름은 저장된 것을 그대로 쓴다 */
    record EditedExercise(
            @NotNull(message = "종목의 순서가 필요합니다.") Integer position,
            @NotEmpty(message = "세트가 하나는 있어야 합니다.")
            List<@NotNull(message = "세트가 비어 있습니다.") @Valid EditedSet> sets) {
    }

    record EditedSet(
            @NotNull(message = "결과가 필요합니다.") SetOutcome outcome,
            @Schema(nullable = true)
            @Min(value = 0, message = "횟수는 0보다 작을 수 없습니다.") @Max(value = 1000, message = "횟수는 1,000까지 쓸 수 있습니다.")
            Integer reps,
            @Schema(nullable = true)
            @Min(value = 1, message = "시간은 1초부터 쓸 수 있습니다.") @Max(value = 86_400, message = "시간은 24시간까지 쓸 수 있습니다.")
            Integer durationSeconds,
            @Schema(nullable = true)
            @Min(value = 1, message = "거리는 1m부터 쓸 수 있습니다.") @Max(value = 1_000_000, message = "거리는 1,000km까지 쓸 수 있습니다.")
            Integer distanceMeters,
            @Schema(nullable = true) @Valid EditedWeight weight,
            @NotNull(message = "워밍업인지가 필요합니다.") Boolean warmup) {
    }

    record EditedWeight(
            @NotNull(message = "중량이 필요합니다.")
            @DecimalMin(value = "0", message = "중량은 0보다 작을 수 없습니다.")
            @DecimalMax(value = "1000", message = "중량은 1,000까지 쓸 수 있습니다.")
            @Digits(integer = 4, fraction = 3, message = "중량은 소수 셋째 자리까지 쓸 수 있습니다.")
            BigDecimal value,
            @NotNull(message = "중량의 단위가 필요합니다.") Weight.Unit unit) {
    }
}
