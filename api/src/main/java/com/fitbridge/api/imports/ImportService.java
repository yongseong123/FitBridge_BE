package com.fitbridge.api.imports;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import com.fitbridge.api.account.Users;
import com.fitbridge.api.common.ApiException;
import com.fitbridge.api.imports.ImportHistory.Batch;
import com.fitbridge.api.imports.ImportHistory.Change;
import com.fitbridge.api.imports.ImportHistory.ChangeType;
import com.fitbridge.api.imports.ImportHistory.Status;
import com.fitbridge.api.rules.RuleSet;
import com.fitbridge.api.rules.Rules;
import com.fitbridge.api.workouts.SavedSessions;
import com.fitbridge.api.workouts.SessionContent;
import com.fitbridge.api.workouts.SessionWriter;
import com.fitbridge.parser.ParsedMemo;
import com.fitbridge.parser.WorkoutSession;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/** 메모를 해석해 저장된 기록과 비교하고, 저장한 가져오기를 보여주고 취소한다. 저장은 {@link CommitService}가 한다. */
@Service
class ImportService {

    private final MemoInterpreter interpreter;
    private final Rules rules;
    private final Users users;
    private final SavedSessions sessions;
    private final SessionWriter writer;
    private final ImportHistory history;
    private final JsonMapper json;
    private final TransactionTemplate transaction;

    ImportService(MemoInterpreter interpreter, Rules rules, Users users, SavedSessions sessions,
            SessionWriter writer, ImportHistory history, JsonMapper json, PlatformTransactionManager transactions) {
        this.interpreter = interpreter;
        this.rules = rules;
        this.users = users;
        this.sessions = sessions;
        this.writer = writer;
        this.history = history;
        this.json = json;
        this.transaction = new TransactionTemplate(transactions);
    }

    /** @param userId 로그인하지 않았으면 비어 있다 */
    PreviewResponse preview(Optional<Long> userId, PreviewRequest request) {
        RuleSet ruleSet = userId.map(rules::load).orElse(RuleSet.EMPTY);
        ParsedMemo memo = interpreter.interpret(
                request.documents(), request.referenceDate(), request.answers(), ruleSet);
        List<SessionChange> changes = userId.map(id -> compare(id, memo.sessions())).orElse(List.of());
        return PreviewResponse.of(request.documents(), memo, ruleSet, changes);
    }

    private List<SessionChange> compare(long userId, List<WorkoutSession> found) {
        Set<LocalDate> dates = found.stream().map(WorkoutSession::date).collect(Collectors.toSet());
        return transaction.execute(status -> SessionChange.compare(found, sessions.onDates(userId, dates)));
    }

    ImportsResponse latest(long userId) {
        return new ImportsResponse(history.latest(userId));
    }

    ImportResponse find(long userId, long importId) {
        return transaction.execute(status -> {
            Batch batch = history.find(userId, importId).orElseThrow(ApiException::notFound);
            return ImportResponse.of(batch, history.changes(userId, importId));
        });
    }

    void undo(long userId, long importId) {
        transaction.executeWithoutResult(status -> {
            users.lock(userId);
            Batch batch = history.find(userId, importId).orElseThrow(ApiException::notFound);
            if (batch.status() == Status.UNDONE) {
                return;
            }
            List<Change> changes = history.changes(userId, importId);
            if (changes.stream().anyMatch(Change::changedLater)) {
                throw ApiException.conflict("IMPORT_CHANGED_LATER",
                        "이후에 고친 기록이 있어 취소할 수 없습니다. 나중 가져오기부터 취소해 주세요.");
            }
            writer.delete(userId, changes.stream()
                    .filter(change -> change.type() == ChangeType.CREATED).map(Change::sessionId).toList());
            writer.replace(userId, changes.stream().filter(change -> change.type() == ChangeType.UPDATED)
                    .collect(Collectors.toMap(Change::sessionId,
                            change -> json.readValue(change.previousSession(), SessionContent.class))));
            history.markUndone(userId, importId);
        });
    }
}
