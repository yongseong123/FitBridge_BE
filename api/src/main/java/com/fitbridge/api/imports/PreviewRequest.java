package com.fitbridge.api.imports;

import java.time.LocalDate;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 메모와 지금까지 고른 모든 답.
 *
 * @param referenceDate 사용자의 오늘 날짜. 연도의 선택지를 만드는 데만 쓴다
 */
record PreviewRequest(
        @NotNull(message = "오늘 날짜가 필요합니다.") LocalDate referenceDate,
        @NotNull(message = "메모가 필요합니다.")
        @Size(min = 1, max = 1, message = "메모는 한 번에 1개만 보낼 수 있습니다.")
        List<@NotNull(message = "메모가 필요합니다.") @Valid Document> documents,
        @NotNull(message = "답 목록이 필요합니다. 없으면 빈 배열을 보내 주세요.")
        List<@NotNull(message = "답이 비어 있습니다.") @Valid Answer> answers) {

    static final int MAX_CONTENT_LENGTH = 200_000;

    record Document(
            @NotNull(message = "메모 구분값이 필요합니다.")
            @Pattern(regexp = "[A-Za-z0-9_-]{1,40}", message = "메모 구분값은 영문, 숫자, -, _로 40자까지 쓸 수 있습니다.")
            String documentId,
            @NotBlank(message = "메모를 입력해 주세요.")
            @Size(max = MAX_CONTENT_LENGTH, message = "메모는 200,000자까지 쓸 수 있습니다.")
            String content) {

        /** 로그에 메모가 남지 않도록 원문을 뺀다. */
        @Override
        public String toString() {
            return "Document[documentId=" + documentId + ", content=(생략)]";
        }
    }

    record Answer(
            @NotNull(message = "질문 키가 필요합니다.") String questionKey,
            @NotNull(message = "선택지 값이 필요합니다.") String choice) {
    }
}
