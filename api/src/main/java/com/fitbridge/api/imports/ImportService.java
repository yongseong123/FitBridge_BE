package com.fitbridge.api.imports;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import com.fitbridge.api.account.Users;
import com.fitbridge.api.common.ApiException;
import com.fitbridge.api.imports.ImportHistory.Batch;
import com.fitbridge.api.imports.ImportHistory.Change;
import com.fitbridge.api.imports.ImportHistory.ChangeType;
import com.fitbridge.api.imports.ImportHistory.Deletion;
import com.fitbridge.api.imports.ImportHistory.Status;
import com.fitbridge.api.rules.RuleSet;
import com.fitbridge.api.rules.Rules;
import com.fitbridge.api.workouts.SavedSession;
import com.fitbridge.api.workouts.SavedSessions;
import com.fitbridge.api.workouts.SessionContent;
import com.fitbridge.api.workouts.SessionWriter;
import com.fitbridge.api.workouts.SessionWriter.NewSession;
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
    private final TransactionTemplate reading;
    private final WriteTransaction writing;

    ImportService(MemoInterpreter interpreter, Rules rules, Users users, SavedSessions sessions,
            SessionWriter writer, ImportHistory history, JsonMapper json, PlatformTransactionManager transactions,
            WriteTransaction writing) {
        this.interpreter = interpreter;
        this.rules = rules;
        this.users = users;
        this.sessions = sessions;
        this.writer = writer;
        this.history = history;
        this.json = json;
        this.reading = new TransactionTemplate(transactions);
        this.writing = writing;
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
        return reading.execute(status -> {
            List<SavedSession> saved = sessions.onDates(userId, dates);
            return SessionChange.compare(found, saved, history.edited(userId, dates), deleted(userId, dates, saved));
        });
    }

    /** 직접 지운 기록의 내용. 지운 뒤에 고친 메모로 다시 저장한 것은 뺀다. */
    private Map<LocalDate, List<SessionContent>> deleted(long userId, Set<LocalDate> dates, List<SavedSession> saved) {
        Map<LocalDate, List<SessionContent>> deleted = new HashMap<>();
        for (Deletion deletion : history.deletions(userId, dates)) {
            SessionContent content = json.readValue(deletion.session(), DeletedSession.class).content();
            Set<Long> createdAfter = history.createdAfter(userId, deletion.importId(), deletion.date());
            if (saved.stream().noneMatch(session ->
                    createdAfter.contains(session.id()) && session.content().sharesExercise(content))) {
                deleted.computeIfAbsent(deletion.date(), date -> new ArrayList<>()).add(content);
            }
        }
        return deleted;
    }

    ImportsResponse latest(long userId) {
        return new ImportsResponse(history.latest(userId));
    }

    ImportResponse find(long userId, long importId) {
        return reading.execute(status -> {
            Batch batch = history.find(userId, importId).orElseThrow(ApiException::notFound);
            return ImportResponse.of(batch, history.changes(userId, importId));
        });
    }

    void undo(long userId, long importId) {
        writing.executeWithoutResult(status -> {
            users.lock(userId);
            Batch batch = history.find(userId, importId).orElseThrow(ApiException::notFound);
            if (batch.status() == Status.UNDONE) {
                return;
            }
            List<Change> changes = history.changes(userId, importId);
            if (changes.stream().anyMatch(Change::changedLater)) {
                throw ApiException.conflict("IMPORT_CHANGED_LATER",
                        "이후에 고치거나 지운 기록이 있어 취소할 수 없습니다. 나중 것부터 취소해 주세요.");
            }
            writer.delete(userId, changes.stream()
                    .filter(change -> change.type() == ChangeType.CREATED).map(Change::sessionId).toList());
            writer.replace(userId, changes.stream().filter(change -> change.type() == ChangeType.UPDATED)
                    .collect(Collectors.toMap(Change::sessionId,
                            change -> json.readValue(change.previousSession(), SessionContent.class))));
            changes.stream().filter(change -> change.type() == ChangeType.DELETED)
                    .forEach(change -> restore(userId, importId, change));
            history.markUndone(userId, importId);
        });
    }

    private void restore(long userId, long importId, Change change) {
        DeletedSession deleted = json.readValue(change.previousSession(), DeletedSession.class);
        List<SavedSession> day = sessions.onDates(userId, List.of(change.date()));
        // 지우기 전부터 있던 똑같은 기록은 사용자가 두 번으로 저장한 것이라 막지 않는다.
        Set<Long> createdAfter = history.createdAfter(userId, importId, change.date());
        if (day.stream().anyMatch(session ->
                createdAfter.contains(session.id()) && session.content().equals(deleted.content()))) {
            throw ApiException.conflict("ALREADY_SAVED", "지운 뒤에 같은 기록을 다시 저장해서 되돌릴 수 없습니다.");
        }
        List<Integer> used = day.stream().map(SavedSession::sequence).toList();
        int sequence = used.contains(deleted.sequence()) ? Collections.max(used) + 1 : deleted.sequence();
        writer.restore(userId, change.sessionId(), deleted.version() + 1,
                new NewSession(change.date(), sequence, deleted.content()));
    }
}
