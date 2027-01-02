package com.fitbridge.api.imports;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.fitbridge.api.account.Users;
import com.fitbridge.api.common.ApiException;
import com.fitbridge.api.common.Sha256;
import com.fitbridge.api.imports.EditRequest.EditedExercise;
import com.fitbridge.api.imports.EditRequest.EditedSet;
import com.fitbridge.api.imports.EditRequest.EditedWeight;
import com.fitbridge.api.imports.ImportHistory.Batch;
import com.fitbridge.api.imports.ImportHistory.ChangeType;
import com.fitbridge.api.imports.ImportHistory.Kind;
import com.fitbridge.api.imports.ImportHistory.NewChange;
import com.fitbridge.api.workouts.ExerciseContent;
import com.fitbridge.api.workouts.SavedSession;
import com.fitbridge.api.workouts.SavedSessions;
import com.fitbridge.api.workouts.SessionContent;
import com.fitbridge.api.workouts.SessionWriter;
import com.fitbridge.api.workouts.SetContent;
import com.fitbridge.api.workouts.Totals;
import com.fitbridge.parser.SetOutcome;
import com.fitbridge.parser.WorkoutSummary;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/** 저장한 기록을 메모 없이 직접 고치고 지운다. 가져오기와 같은 이력에 남겨 같은 방법으로 되돌린다. */
@Service
class SessionEditor {

    private final Users users;
    private final SavedSessions sessions;
    private final SessionWriter writer;
    private final ImportHistory history;
    private final JsonMapper json;
    private final TransactionTemplate reading;
    private final WriteTransaction writing;

    SessionEditor(Users users, SavedSessions sessions, SessionWriter writer, ImportHistory history, JsonMapper json,
            PlatformTransactionManager transactions, WriteTransaction writing) {
        this.users = users;
        this.sessions = sessions;
        this.writer = writer;
        this.history = history;
        this.json = json;
        this.reading = new TransactionTemplate(transactions);
        this.writing = writing;
    }

    EditPreview preview(long userId, long sessionId, EditRequest request) {
        return reading.execute(status -> {
            SavedSession session = find(userId, sessionId, request.expectedVersion());
            return new EditPreview(totals(session, session.content()), totals(session, edit(session.content(), request)));
        });
    }

    private static Totals totals(SavedSession session, SessionContent content) {
        return Totals.of(WorkoutSummary.of(List.of(content.toWorkoutSession(session.date(), session.sequence()))));
    }

    void edit(long userId, long sessionId, UUID requestId, EditRequest request) {
        once(userId, requestId, Kind.EDIT, List.of(sessionId, request), () -> {
            SavedSession session = find(userId, sessionId, request.expectedVersion());
            SessionContent before = session.content();
            SessionContent after = edit(before, request);
            if (after.equals(before)) {
                return Optional.empty();
            }
            writer.replace(userId, Map.of(sessionId, after));
            return Optional.of(change(session, ChangeType.UPDATED, before));
        });
    }

    void delete(long userId, long sessionId, UUID requestId, int expectedVersion) {
        once(userId, requestId, Kind.DELETE, List.of(sessionId, expectedVersion), () -> {
            SavedSession session = find(userId, sessionId, expectedVersion);
            DeletedSession before = new DeletedSession(session.sequence(), session.version(), session.content());
            writer.delete(userId, List.of(sessionId));
            return Optional.of(change(session, ChangeType.DELETED, before));
        });
    }

    private interface Edit {

        /** @return 이력에 남길 변경. 달라진 것이 없으면 비어 있다 */
        Optional<NewChange> run();
    }

    /** 응답을 받지 못해 같은 요청을 다시 보냈으면 처리하지 않고 끝낸다. */
    private void once(long userId, UUID requestId, Kind kind, List<?> request, Edit edit) {
        String hash = Sha256.hex(json.writeValueAsBytes(List.of(kind, request)));
        writing.executeWithoutResult(status -> {
            users.lock(userId);
            Optional<Batch> earlier = history.findByRequest(userId, requestId);
            if (earlier.isPresent()) {
                earlier.get().requireSameRequest(hash);
                return;
            }
            edit.run().ifPresent(change ->
                    history.addChanges(history.addDirect(userId, requestId, hash, kind), List.of(change)));
        });
    }

    private NewChange change(SavedSession session, ChangeType type, Object before) {
        return new NewChange(
                session.id(), session.date(), type, "session:" + session.id(), json.writeValueAsString(before));
    }

    private SavedSession find(long userId, long sessionId, int expectedVersion) {
        SavedSession session = sessions.find(userId, sessionId).orElseThrow(ApiException::notFound);
        if (session.version() != expectedVersion) {
            throw ApiException.conflict("WORKOUT_CHANGED", "그사이 기록이 바뀌었습니다. 다시 불러온 뒤 고쳐 주세요.");
        }
        return session;
    }

    private static SessionContent edit(SessionContent saved, EditRequest request) {
        List<ExerciseContent> exercises = new ArrayList<>();
        int last = 0;
        for (EditedExercise edited : request.exercises()) {
            if (edited.position() <= last || edited.position() > saved.exercises().size()) {
                throw ApiException.invalid("저장된 종목을 순서대로 한 번씩 보내 주세요.");
            }
            last = edited.position();
            ExerciseContent exercise = saved.exercises().get(last - 1);
            exercises.add(new ExerciseContent(exercise.name(), exercise.standardName(),
                    edited.sets().stream().map(SessionEditor::toContent).toList()));
        }
        return new SessionContent(exercises).requireWithinLimit();
    }

    private static SetContent toContent(EditedSet set) {
        if (set.reps() == null && set.durationSeconds() == null && set.distanceMeters() == null) {
            throw ApiException.invalid("횟수, 시간, 거리 가운데 하나는 있어야 합니다.");
        }
        if (set.reps() != null && set.reps() == 0 && set.outcome() != SetOutcome.FAILURE) {
            throw ApiException.invalid("0회는 실패한 세트에만 쓸 수 있습니다.");
        }
        EditedWeight weight = set.weight();
        return new SetContent(set.outcome(), set.reps(), set.durationSeconds(), set.distanceMeters(),
                weight == null ? null : weight.value(), weight == null ? null : weight.unit(), set.warmup());
    }
}
