package com.fitbridge.api.imports;

import com.fitbridge.api.workouts.Totals;

/** 고치기 전과 후의 그 기록의 합계 */
record EditPreview(Totals before, Totals after) {
}
