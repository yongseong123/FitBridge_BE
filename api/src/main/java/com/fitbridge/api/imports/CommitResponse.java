package com.fitbridge.api.imports;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.fitbridge.api.imports.ImportHistory.Batch;
import com.fitbridge.api.imports.ImportHistory.Change;
import com.fitbridge.api.imports.ImportHistory.ChangeType;
import com.fitbridge.api.imports.ImportHistory.Status;
import io.swagger.v3.oas.annotations.media.Schema;

/** 저장 결과. 같은 요청을 다시 보내도 같은 내용이다. */
record CommitResponse(long importId, UUID requestId, Status status, Instant createdAt, List<CommittedChange> changes) {

    static CommitResponse of(Batch batch, List<Change> changes) {
        return new CommitResponse(batch.id(), batch.requestId(), batch.status(), batch.createdAt(),
                changes.stream()
                        .map(change -> new CommittedChange(change.sessionKey(), change.type(), change.currentSessionId()))
                        .toList());
    }

    /** @param sessionId 저장한 뒤 취소하거나 지워서 기록이 없으면 {@code null} */
    record CommittedChange(String sessionKey, ChangeType changeType, @Schema(nullable = true) Long sessionId) {
    }
}
