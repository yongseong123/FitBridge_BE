package com.fitbridge.api.workouts;

import java.util.ArrayList;
import java.util.List;

import com.fitbridge.parser.SetOutcome;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 저장한 기록과 메모의 차이 하나.
 *
 * @param exercise 종목 이름. 메모에 있으면 메모의 이름을 쓴다
 * @param position 종목이면 종목의 순서, 세트면 그 종목 안의 순서 (1부터 시작)
 * @param before   저장된 내용. 없었으면 {@code null}
 * @param after    메모의 내용. 없으면 {@code null}
 */
public record SessionDifference(
        String exercise,
        Type type,
        int position,
        @Schema(nullable = true) String before,
        @Schema(nullable = true) String after) {

    public enum Type {
        EXERCISE_ADDED,
        /** 메모에 없는 종목. 저장된 기록에서 지우지 않는다. */
        EXERCISE_MISSING,
        /** 종목의 순서가 바뀜 */
        EXERCISE_MOVED,
        SET_ADDED,
        SET_REMOVED,
        SET_CHANGED
    }

    /** 이름은 메모에서 그대로 가져온 글이라 뺀다. */
    @Override
    public String toString() {
        return "SessionDifference[type=" + type + ", position=" + position + "]";
    }

    static List<SessionDifference> between(SessionContent saved, SessionContent memo) {
        List<SessionDifference> result = new ArrayList<>();
        int[] matches = saved.match(memo);
        int last = -1;
        for (int i = 0; i < matches.length; i++) {
            ExerciseContent after = memo.exercises().get(i);
            if (matches[i] < 0) {
                result.add(new SessionDifference(after.name(), Type.EXERCISE_ADDED, i + 1, null, describe(after)));
                continue;
            }
            if (matches[i] < last) {
                result.add(new SessionDifference(after.name(), Type.EXERCISE_MOVED, i + 1,
                        matches[i] + 1 + "번째", i + 1 + "번째"));
            }
            last = Math.max(last, matches[i]);
            addSets(result, after.name(), saved.exercises().get(matches[i]).sets(), after.sets());
        }
        for (int index : saved.unmatched(matches)) {
            ExerciseContent before = saved.exercises().get(index);
            result.add(new SessionDifference(before.name(), Type.EXERCISE_MISSING, index + 1, describe(before), null));
        }
        return result;
    }

    private static void addSets(
            List<SessionDifference> result, String exercise, List<SetContent> saved, List<SetContent> memo) {
        for (int i = 0; i < Math.max(saved.size(), memo.size()); i++) {
            String before = i < saved.size() ? describe(saved.get(i)) : null;
            String after = i < memo.size() ? describe(memo.get(i)) : null;
            if (before == null) {
                result.add(new SessionDifference(exercise, Type.SET_ADDED, i + 1, null, after));
            } else if (after == null) {
                result.add(new SessionDifference(exercise, Type.SET_REMOVED, i + 1, before, null));
            } else if (!saved.get(i).equals(memo.get(i))) {
                result.add(new SessionDifference(exercise, Type.SET_CHANGED, i + 1, before, after));
            }
        }
    }

    private static String describe(ExerciseContent exercise) {
        return String.join(", ", exercise.sets().stream().map(SessionDifference::describe).toList());
    }

    /** {@code 45kg 8회}처럼 사람이 읽는 글로 바꾼다. */
    private static String describe(SetContent set) {
        List<String> words = new ArrayList<>();
        if (set.warmup()) {
            words.add("워밍업");
        }
        if (set.weight() != null) {
            words.add(set.weight().toPlainString() + set.unit().name().toLowerCase());
        }
        if (set.reps() != null) {
            words.add(set.reps() + "회");
        }
        if (set.distanceMeters() != null) {
            words.add(set.distanceMeters() + "m");
        }
        if (set.durationSeconds() != null) {
            words.add(set.durationSeconds() + "초");
        }
        if (set.outcome() != SetOutcome.SUCCESS) {
            words.add(set.outcome() == SetOutcome.FAILURE ? "실패" : "결과 모름");
        }
        return String.join(" ", words);
    }
}
