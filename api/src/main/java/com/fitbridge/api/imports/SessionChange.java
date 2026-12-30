package com.fitbridge.api.imports;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.fitbridge.api.workouts.SavedSession;
import com.fitbridge.api.workouts.SessionContent;
import com.fitbridge.api.workouts.SessionDifference;
import com.fitbridge.parser.WorkoutSession;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 메모의 기록 하나를 저장된 기록과 비교한 결과.
 *
 * @param matchedSessionId   짝이 되는 저장된 기록. 고를 수 없으면 {@code null}
 * @param existingSessionIds 그 날짜에 저장된 모든 기록. 새 기록으로 저장할 때 {@code expectedSessionIds}로 돌려준다
 * @param candidates         고칠 수 있는 기록과 각각의 차이
 */
record SessionChange(
        String sessionKey,
        Status status,
        @Schema(nullable = true) Long matchedSessionId,
        List<Long> existingSessionIds,
        List<Candidate> candidates) {

    enum Status {
        /** 짝이 될 기록이 없음 */
        NEW,
        /** 저장된 기록과 같음 */
        SAME,
        /** 저장된 기록과 일부가 다름 */
        CHANGED,
        /** 어느 기록을 고칠지, 따로 둘지 골라야 함 */
        CONFLICT
    }

    record Candidate(long sessionId, int version, int sequence, List<SessionDifference> differences) {

        static Candidate of(SavedSession saved, SessionContent memo) {
            return new Candidate(saved.id(), saved.version(), saved.sequence(), saved.content().differencesFrom(memo));
        }
    }

    /** 메모의 기록 순서대로 돌려준다. */
    static List<SessionChange> compare(List<WorkoutSession> sessions, List<SavedSession> saved) {
        Map<LocalDate, List<WorkoutSession>> byDate = new TreeMap<>();
        sessions.forEach(session -> byDate.computeIfAbsent(session.date(), date -> new ArrayList<>()).add(session));
        Map<String, SessionChange> changes = new HashMap<>();
        byDate.forEach((date, day) ->
                compareDay(day, saved.stream().filter(session -> session.date().equals(date)).toList(), changes));
        return sessions.stream().map(session -> changes.get(session.key())).toList();
    }

    private static void compareDay(
            List<WorkoutSession> sessions, List<SavedSession> saved, Map<String, SessionChange> changes) {
        List<Long> existing = saved.stream().map(SavedSession::id).toList();
        List<SavedSession> left = new ArrayList<>(saved);
        List<WorkoutSession> different = new ArrayList<>();
        for (WorkoutSession session : sessions) {
            SessionContent memo = SessionContent.of(session);
            SavedSession same = left.stream()
                    .filter(candidate -> candidate.content().differencesFrom(memo).isEmpty()).findFirst().orElse(null);
            if (same == null) {
                different.add(session);
                continue;
            }
            left.remove(same);
            changes.put(session.key(), new SessionChange(
                    session.key(), Status.SAME, same.id(), existing, List.of(Candidate.of(same, memo))));
        }
        for (WorkoutSession session : different) {
            SessionContent memo = SessionContent.of(session);
            boolean matched = left.size() == 1 && different.size() == 1
                    && left.getFirst().content().sharesExercise(memo);
            Status status = left.isEmpty() ? Status.NEW : matched ? Status.CHANGED : Status.CONFLICT;
            changes.put(session.key(), new SessionChange(session.key(), status,
                    matched ? left.getFirst().id() : null, existing,
                    left.stream().map(candidate -> Candidate.of(candidate, memo)).toList()));
        }
    }
}
