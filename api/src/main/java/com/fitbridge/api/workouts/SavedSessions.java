package com.fitbridge.api.workouts;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import com.fitbridge.api.common.DateRange;
import com.fitbridge.parser.WorkoutSession;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 저장한 운동 기록을 사용자별로 읽는다. 트랜잭션은 부르는 쪽에서 시작한다. */
@Component
@Transactional(propagation = Propagation.MANDATORY)
public class SavedSessions {

    private final SavedSessionRepository repository;

    SavedSessions(SavedSessionRepository repository) {
        this.repository = repository;
    }

    /** 날짜와 회차 순서로 돌려준다. */
    public List<SavedSession> between(long userId, DateRange range) {
        return withSets(repository.findBetween(userId, range.start(), range.end()));
    }

    /** 날짜와 회차 순서로 돌려준다. */
    public List<SavedSession> onDates(long userId, Collection<LocalDate> dates) {
        return dates.isEmpty() ? List.of() : withSets(repository.findOnDates(userId, dates));
    }

    /** 통계를 낼 기록. 날짜와 회차 순서로 돌려준다. */
    public List<WorkoutSession> workoutsBetween(long userId, DateRange range) {
        List<WorkoutSession> result = new ArrayList<>();
        List<SavedSetRow> rows = repository.findRowsBetween(userId, range.start(), range.end());
        for (int start = 0; start < rows.size(); ) {
            SavedSetRow first = rows.get(start);
            List<ExerciseContent> exercises = new ArrayList<>();
            int end = start;
            while (end < rows.size() && rows.get(end).sessionId() == first.sessionId()) {
                SavedSetRow exercise = rows.get(end);
                List<SetContent> sets = new ArrayList<>();
                for (; end < rows.size() && rows.get(end).sessionId() == first.sessionId()
                        && Objects.equals(rows.get(end).exerciseId(), exercise.exerciseId()); end++) {
                    if (rows.get(end).outcome() != null) {
                        sets.add(rows.get(end).content());
                    }
                }
                if (exercise.exerciseId() != null) {
                    exercises.add(new ExerciseContent(exercise.originalName(), exercise.standardName(), sets));
                }
            }
            result.add(new SessionContent(exercises).toWorkoutSession(first.date(), first.sequence()));
            start = end;
        }
        return result;
    }

    private List<SavedSession> withSets(List<SavedSession> sessions) {
        if (!sessions.isEmpty()) {
            repository.loadSets(sessions);
        }
        return sessions;
    }

    public Optional<SavedSession> find(long userId, long sessionId) {
        return repository.findByIdAndUserId(sessionId, userId).map(session -> withSets(List.of(session)).getFirst());
    }
}
