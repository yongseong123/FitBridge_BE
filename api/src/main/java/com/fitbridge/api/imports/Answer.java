package com.fitbridge.api.imports;

import jakarta.validation.constraints.NotNull;

/** 질문 하나에 고른 답 */
record Answer(
        @NotNull(message = "질문 키가 필요합니다.") String questionKey,
        @NotNull(message = "선택지 값이 필요합니다.") String choice) {
}
