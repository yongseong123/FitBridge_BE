package com.fitbridge.api.workouts;

import java.math.BigDecimal;

import com.fitbridge.parser.Weight;

/** 메모에 적힌 중량과 단위 */
public record WeightItem(BigDecimal value, Weight.Unit unit) {
}
