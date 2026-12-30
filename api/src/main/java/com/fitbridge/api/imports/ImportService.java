package com.fitbridge.api.imports;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.fitbridge.api.account.Users;
import com.fitbridge.api.common.ApiException;
import com.fitbridge.api.common.Sha256;
import com.fitbridge.api.imports.CommitRequest.Action;
import com.fitbridge.api.imports.CommitRequest.Decision;
import com.fitbridge.api.imports.ImportHistory.Batch;
import com.fitbridge.api.imports.ImportHistory.Change;
import com.fitbridge.api.imports.ImportHistory.ChangeType;
import com.fitbridge.api.imports.ImportHistory.NewChange;
import com.fitbridge.api.imports.ImportHistory.Status;
import com.fitbridge.api.rules.Rule;
import com.fitbridge.api.rules.RuleSet;
import com.fitbridge.api.rules.Rules;
import com.fitbridge.api.workouts.SavedSession;
import com.fitbridge.api.workouts.SavedSessions;
import com.fitbridge.api.workouts.SessionContent;
import com.fitbridge.api.workouts.SessionWriter;
import com.fitbridge.api.workouts.SessionWriter.NewSession;
import com.fitbridge.parser.ParsedMemo;
import com.fitbridge.parser.Question;
import com.fitbridge.parser.WorkoutMemoParser;
import com.fitbridge.parser.WorkoutSession;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * 메모를 저장된 기록과 비교하고, 확인받은 기록을 저장하고 취소한다.
 *
 * <p>화면이 보낸 해석 결과는 믿지 않고 메모를 다시 해석한다. 한 사용자의 저장과 취소는 사용자 줄을 잠가 한 번에 하나씩 처리한다.
 */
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

    // ---- 미리보기

    /** @param userId 로그인하지 않았으면 비어 있다 */
    PreviewResponse preview(Optional<Long> userId, PreviewRequest request) {
        RuleSet ruleSet = userId.map(rules::load).orElse(RuleSet.EMPTY);
        ParsedMemo memo = interpreter.interpret(
                request.documents(), request.referenceDate(), request.answers(), ruleSet);
        List<SessionChange> changes = userId.map(id -> compare(id, memo.sessions())).orElse(List.of());
        return PreviewResponse.of(request.documents(), memo, changes);
    }

    private List<SessionChange> compare(long userId, List<WorkoutSession> found) {
        return transaction.execute(status -> SessionChange.compare(found, sessions.onDates(userId, dates(found))));
    }

    // ---- 저장

    /** @param replayed 이미 처리한 요청이라 앞의 결과를 돌려줬는지 */
    record CommitResult(CommitResponse response, boolean replayed) {
    }

    CommitResult commit(long userId, CommitRequest request) {
        validate(request.decisions());
        String hash = Sha256.hex(json.writeValueAsBytes(request));
        Optional<CommitResult> earlier = replay(userId, request, hash);
        if (earlier.isPresent()) {
            return earlier.get();
        }
        RuleSet ruleSet = rules.load(userId);
        // 미리보기 뒤에 바뀐 규칙이 화면에서 보지 못한 해석을 저장하지 않도록, 표기의 해석은 보낸 답만 쓴다.
        ParsedMemo memo = interpreter.interpret(
                request.documents(), request.referenceDate(), request.answers(), ruleSet.aliases());
        Map<String, WorkoutSession> chosen = choose(request.decisions(), memo);
        String appliedRules = json.writeValueAsString(appliedRules(memo, ruleSet));
        return transaction.execute(status -> {
            users.lock(userId);
            // 같은 요청이 동시에 왔으면 앞의 것이 끝난 뒤 그 결과를 돌려준다.
            return replay(userId, request, hash).orElseGet(() -> {
                long importId = history.add(
                        userId, request.requestId(), hash, WorkoutMemoParser.VERSION, appliedRules);
                save(userId, importId, request.decisions(), chosen, memo.sessions());
                return new CommitResult(response(userId, history.find(userId, importId).orElseThrow()), false);
            });
        });
    }

    private Optional<CommitResult> replay(long userId, CommitRequest request, String hash) {
        return history.findByRequest(userId, request.requestId()).map(batch -> {
            if (!batch.requestHash().equals(hash)) {
                throw ApiException.conflict("REQUEST_ID_REUSED", "같은 요청 구분값으로 다른 내용을 보냈습니다.");
            }
            return new CommitResult(response(userId, batch), true);
        });
    }

    private CommitResponse response(long userId, Batch batch) {
        return CommitResponse.of(batch, history.changes(userId, batch.id()));
    }

    private static void validate(List<Decision> decisions) {
        Set<String> keys = new HashSet<>();
        Set<Long> targets = new HashSet<>();
        for (Decision decision : decisions) {
            if (!keys.add(decision.sessionKey())) {
                throw ApiException.invalid("같은 기록을 두 번 저장할 수 없습니다.");
            }
            if (decision.action() == Action.CREATE) {
                if (decision.expectedSessionIds() == null) {
                    throw ApiException.invalid("새로 저장하려면 미리보기에서 본 그 날짜의 기록 번호가 필요합니다.");
                }
            } else if (decision.targetSessionId() == null || decision.expectedVersion() == null) {
                throw ApiException.invalid("고치려면 기록 번호와 버전이 필요합니다.");
            } else if (!targets.add(decision.targetSessionId())) {
                throw ApiException.invalid("한 기록을 두 번 고칠 수 없습니다.");
            }
        }
    }

    private static Map<String, WorkoutSession> choose(List<Decision> decisions, ParsedMemo memo) {
        Map<String, WorkoutSession> found = memo.sessions().stream()
                .collect(Collectors.toMap(WorkoutSession::key, Function.identity()));
        Set<String> keys = decisions.stream().map(Decision::sessionKey).collect(Collectors.toSet());
        boolean missing = !found.keySet().containsAll(keys);
        boolean unanswered = missing && memo.questions().stream().anyMatch(question -> question.selected() == null);
        if (unanswered
                || memo.hasOpenQuestion(found.values().stream().filter(session -> keys.contains(session.key())).toList())) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "UNRESOLVED_QUESTIONS",
                    "저장하려는 날짜에 답하지 않은 질문이 있습니다.");
        }
        if (missing) {
            throw outdated();
        }
        return found;
    }

    /** @param found 메모에서 읽은 모든 기록. 저장할 것이 이미 저장됐는지는 고르지 않은 기록까지 봐야 알 수 있다 */
    private void save(long userId, long importId, List<Decision> decisions, Map<String, WorkoutSession> chosen,
            List<WorkoutSession> found) {
        List<WorkoutSession> targets = decisions.stream().map(decision -> chosen.get(decision.sessionKey())).toList();
        Map<LocalDate, List<SavedSession>> saved = sessions.onDates(userId, dates(targets)).stream()
                .collect(Collectors.groupingBy(SavedSession::date));
        for (Decision decision : decisions) {
            check(userId, decision, saved.getOrDefault(chosen.get(decision.sessionKey()).date(), List.of()));
        }
        rejectSaved(decisions, found, saved);
        Map<LocalDate, Integer> lastSequence = new HashMap<>();
        saved.forEach((date, day) -> day.forEach(session -> lastSequence.merge(date, session.sequence(), Math::max)));
        List<NewSession> created = new ArrayList<>();
        Map<Long, SessionContent> replaced = new HashMap<>();
        Map<Long, String> previous = new HashMap<>();
        for (Decision decision : decisions) {
            WorkoutSession session = chosen.get(decision.sessionKey());
            SessionContent content = SessionContent.of(session);
            if (decision.action() == Action.CREATE) {
                created.add(new NewSession(
                        session.date(), lastSequence.merge(session.date(), 1, Integer::sum), content));
            } else {
                SavedSession target = target(saved.get(session.date()), decision).orElseThrow();
                SessionContent before = target.content();
                replaced.put(target.id(), requireWithinLimit(before.updatedBy(content)));
                previous.put(target.id(), json.writeValueAsString(before));
            }
        }
        Iterator<Long> createdIds = writer.create(userId, created).iterator();
        writer.replace(userId, replaced);
        history.addChanges(importId, decisions.stream().map(decision -> {
            LocalDate date = chosen.get(decision.sessionKey()).date();
            return decision.action() == Action.CREATE
                    ? new NewChange(createdIds.next(), date, ChangeType.CREATED, decision.sessionKey(), null)
                    : new NewChange(decision.targetSessionId(), date, ChangeType.UPDATED, decision.sessionKey(),
                            previous.get(decision.targetSessionId()));
        }).toList());
    }

    /** 메모에 없는 종목을 남기므로 고칠 때마다 기록이 커질 수 있다. */
    private static SessionContent requireWithinLimit(SessionContent content) {
        if (content.countSets() > WorkoutMemoParser.MAX_SETS) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "TOO_MANY_SETS",
                    "한 기록의 세트가 " + WorkoutMemoParser.MAX_SETS + "개를 넘습니다.");
        }
        return content;
    }

    /** 저장된 기록과 똑같은 기록을 한 번 더 만들지 않는다. */
    private static void rejectSaved(
            List<Decision> decisions, List<WorkoutSession> found, Map<LocalDate, List<SavedSession>> saved) {
        Set<String> created = decisions.stream().filter(decision -> decision.action() == Action.CREATE)
                .map(Decision::sessionKey).collect(Collectors.toSet());
        boolean exists = SessionChange.compare(found, saved.values().stream().flatMap(List::stream).toList()).stream()
                .anyMatch(change -> change.status() == SessionChange.Status.SAME && created.contains(change.sessionKey()));
        if (exists) {
            throw ApiException.conflict("ALREADY_SAVED", "이미 저장한 기록입니다.");
        }
    }

    /** 미리보기에서 본 상태와 지금이 같은지 확인한다. */
    private void check(long userId, Decision decision, List<SavedSession> day) {
        if (decision.action() == Action.CREATE) {
            Set<Long> now = day.stream().map(SavedSession::id).collect(Collectors.toSet());
            if (!now.equals(Set.copyOf(decision.expectedSessionIds()))) {
                throw outdated();
            }
            return;
        }
        SavedSession target = target(day, decision).orElseThrow(() ->
                sessions.find(userId, decision.targetSessionId()).isPresent()
                        ? ApiException.invalid("다른 날짜의 기록은 고칠 수 없습니다.") : ApiException.notFound());
        if (target.version() != decision.expectedVersion()) {
            throw outdated();
        }
    }

    private static Optional<SavedSession> target(List<SavedSession> day, Decision decision) {
        return day.stream().filter(session -> session.id() == decision.targetSessionId()).findFirst();
    }

    private static ApiException outdated() {
        return ApiException.conflict("PREVIEW_OUTDATED", "저장된 기록이 바뀌었습니다. 다시 확인해 주세요.");
    }

    /** 나중에 결과를 설명할 수 있도록 고른 답과 규칙의 버전만 남긴다. 메모와 별칭의 글은 넣지 않는다. */
    private record AppliedRule(String questionKey, String choice, Long ruleId, Integer ruleVersion) {

        static AppliedRule of(Question question, Optional<Rule> rule) {
            Optional<Rule> used = rule.filter(saved -> saved.choice().equals(question.selected()));
            return new AppliedRule(question.key(), question.selected(),
                    used.map(Rule::id).orElse(null), used.map(Rule::version).orElse(null));
        }
    }

    private static List<AppliedRule> appliedRules(ParsedMemo memo, RuleSet ruleSet) {
        List<AppliedRule> applied = new ArrayList<>();
        memo.questions().stream()
                .filter(question -> question.selected() != null)
                .forEach(question -> applied.add(AppliedRule.of(question, ruleSet.forQuestion(question.key()))));
        memo.sessions().stream()
                .flatMap(session -> session.exercises().stream())
                .flatMap(exercise -> ruleSet.forExercise(exercise.name()).stream())
                .distinct()
                .forEach(alias -> applied.add(new AppliedRule(null, null, alias.id(), alias.version())));
        return applied;
    }

    // ---- 이력과 취소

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

    private static Set<LocalDate> dates(List<WorkoutSession> found) {
        return found.stream().map(WorkoutSession::date).collect(Collectors.toSet());
    }
}
