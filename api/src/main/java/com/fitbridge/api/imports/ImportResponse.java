package com.fitbridge.api.imports;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import com.fitbridge.api.imports.ImportHistory.Batch;
import com.fitbridge.api.imports.ImportHistory.Change;
import com.fitbridge.api.imports.ImportHistory.ChangeType;
import com.fitbridge.api.imports.ImportHistory.Kind;
import com.fitbridge.api.imports.ImportHistory.Status;
import io.swagger.v3.oas.annotations.media.Schema;

/** 가져오기나 직접 고치고 지운 것 하나와 그 변경 */
record ImportResponse(
        long importId, Kind kind, Status status, Instant createdAt, boolean undoable, List<ImportedChange> changes) {

    static ImportResponse of(Batch batch, List<Change> changes) {
        boolean undoable = batch.status() == Status.COMPLETED && changes.stream().noneMatch(Change::changedLater);
        return new ImportResponse(batch.id(), batch.kind(), batch.status(), batch.createdAt(), undoable,
                changes.stream()
                        .map(change -> new ImportedChange(
                                change.currentSessionId(), change.date(), change.type(), change.changedLater()))
                        .toList());
    }

    /** @param sessionId 지금 없는 기록이면 {@code null} */
    record ImportedChange(
            @Schema(nullable = true) Long sessionId, LocalDate date, ChangeType changeType, boolean changedLater) {
    }
}
