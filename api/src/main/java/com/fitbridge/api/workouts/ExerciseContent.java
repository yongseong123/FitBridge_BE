package com.fitbridge.api.workouts;

import java.util.List;

import com.fitbridge.parser.Exercise;
import com.fitbridge.parser.ExerciseNames;

/**
 * 저장하고 비교하는 종목의 값.
 *
 * @param name         메모에 적힌 이름
 * @param standardName 표준 이름. 모르는 종목이면 {@code null}
 */
public record ExerciseContent(String name, String standardName, List<SetContent> sets) {

    public ExerciseContent {
        sets = List.copyOf(sets);
    }

    static ExerciseContent of(Exercise exercise) {
        return new ExerciseContent(
                exercise.name(), exercise.standardName(), exercise.sets().stream().map(SetContent::of).toList());
    }

    /** 이름을 다르게 적었어도 표준 이름이 같으면 같은 종목이다. */
    public boolean isSameExercise(ExerciseContent other) {
        return ExerciseNames.normalize(name).equals(ExerciseNames.normalize(other.name))
                || standardName != null && standardName.equals(other.standardName);
    }

    /** 이름은 메모에서 그대로 가져온 글이라 뺀다. */
    @Override
    public String toString() {
        return "ExerciseContent[name=(생략), sets=" + sets.size() + "개]";
    }
}
