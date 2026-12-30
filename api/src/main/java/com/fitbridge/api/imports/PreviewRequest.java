package com.fitbridge.api.imports;

import java.time.LocalDate;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 메모와 지금까지 고른 모든 답.
 *
 * @param referenceDate 사용자의 오늘 날짜. 연도의 선택지를 만드는 데만 쓴다
 */
record PreviewRequest(
        @NotNull(message = "오늘 날짜가 필요합니다.") LocalDate referenceDate,
        @NotNull(message = "메모가 필요합니다.")
        @Size(min = 1, max = Document.MAX_COUNT, message = "메모는 한 번에 10개까지 보낼 수 있습니다.")
        @Document.ValidTogether
        List<@NotNull(message = "메모가 필요합니다.") @Valid Document> documents,
        @NotNull(message = "답 목록이 필요합니다. 없으면 빈 배열을 보내 주세요.")
        List<@NotNull(message = "답이 비어 있습니다.") @Valid Answer> answers) {
}
