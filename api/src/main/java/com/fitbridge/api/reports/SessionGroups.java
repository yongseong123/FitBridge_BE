package com.fitbridge.api.reports;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import com.fitbridge.api.common.DateRange;
import com.fitbridge.parser.BodyPart;
import com.fitbridge.parser.Exercise;
import com.fitbridge.parser.ExerciseNames;
import com.fitbridge.parser.WorkoutSession;

/** 통계를 낼 기록을 기간, 종목, 부위로 나눈다. */
final class SessionGroups {

    private SessionGroups() {
    }

    static List<WorkoutSession> within(DateRange range, List<WorkoutSession> sessions) {
        return sessions.stream()
                .filter(session -> !session.date().isBefore(range.start()) && !session.date().isAfter(range.end()))
                .toList();
    }

    /** 표준 이름이 같으면 같은 종목이다. 모르는 종목은 적힌 이름으로 모으고 띄어쓰기는 구분하지 않는다. */
    static Map<String, List<WorkoutSession>> byExercise(List<WorkoutSession> sessions) {
        return splitBy(sessions, exercise -> ExerciseNames.normalize(displayName(exercise)));
    }

    /** 부위를 모르는 종목은 {@code null}에 모은다. */
    static Map<BodyPart, List<WorkoutSession>> byBodyPart(List<WorkoutSession> sessions) {
        return splitBy(sessions, exercise -> ExerciseNames.bodyPart(displayName(exercise)));
    }

    /** 한 종목만 담은 기록들의 이름. 여러 가지로 적었으면 먼저 적은 이름을 쓴다. */
    static String exerciseName(List<WorkoutSession> sessions) {
        return displayName(sessions.getFirst().exercises().getFirst());
    }

    private static String displayName(Exercise exercise) {
        return exercise.standardName() != null ? exercise.standardName() : exercise.name();
    }

    /** 종목마다 값을 구해 같은 값끼리 모은다. 기록에 처음 나온 순서를 지킨다. */
    private static <K> Map<K, List<WorkoutSession>> splitBy(List<WorkoutSession> sessions, Function<Exercise, K> key) {
        Map<K, List<WorkoutSession>> groups = new LinkedHashMap<>();
        for (WorkoutSession session : sessions) {
            for (Exercise exercise : session.exercises()) {
                groups.computeIfAbsent(key.apply(exercise), group -> new ArrayList<>())
                        .add(new WorkoutSession(session.key(), session.date(), session.sequence(), List.of(exercise)));
            }
        }
        return groups;
    }
}
