package com.fitbridge.api.imports;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 미리보기에 보낸 메모와 답, 그리고 날짜마다 고른 저장 방법.
 *
 * @param requestId 저장 버튼을 누를 때 만든 값. 재전송할 때는 같은 값을 쓴다
 */
record CommitRequest(
        @NotNull(message = "요청 구분값이 필요합니다.") UUID requestId,
        @NotNull(message = "오늘 날짜가 필요합니다.") LocalDate referenceDate,
        @NotNull(message = "메모가 필요합니다.")
        @Size(min = 1, max = Document.MAX_COUNT, message = "메모는 한 번에 10개까지 보낼 수 있습니다.")
        @Document.ValidTogether
        List<@NotNull(message = "메모가 필요합니다.") @Valid Document> documents,
        @NotNull(message = "답 목록이 필요합니다. 없으면 빈 배열을 보내 주세요.")
        List<@NotNull(message = "답이 비어 있습니다.") @Valid Answer> answers,
        @NotNull(message = "저장할 기록이 필요합니다.")
        @Size(min = 1, max = 5000, message = "저장할 기록을 골라 주세요.")
        List<@NotNull(message = "저장할 기록이 비어 있습니다.") @Valid Decision> decisions) {

    /**
     * 기록 하나를 어떻게 저장할지.
     *
     * @param targetSessionId    고칠 기록. {@code UPDATE}일 때 필요하다
     * @param expectedVersion    미리보기에서 본 버전. {@code UPDATE}일 때 필요하다
     * @param expectedSessionIds 미리보기에서 본 그 날짜의 모든 기록. {@code CREATE}일 때 필요하고, 없었으면 빈 배열이다
     */
    record Decision(
            @NotNull(message = "기록 구분값이 필요합니다.") String sessionKey,
            @NotNull(message = "저장 방법이 필요합니다.") Action action,
            @Schema(nullable = true) Long targetSessionId,
            @Schema(nullable = true) Integer expectedVersion,
            @Schema(nullable = true) List<@NotNull(message = "기록 번호가 비어 있습니다.") Long> expectedSessionIds) {
    }

    enum Action {
        /** 새 기록으로 저장 */
        CREATE,
        /** 저장된 기록을 고침 */
        UPDATE
    }
}
