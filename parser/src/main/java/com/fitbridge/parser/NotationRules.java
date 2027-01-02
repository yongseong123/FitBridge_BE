package com.fitbridge.parser;

import java.util.Map;
import java.util.Set;

/**
 * 다음 메모에도 적용하도록 저장할 수 있는 질문과 선택지.
 *
 * <p>줄이나 종목, 날짜 하나에만 해당하는 질문은 저장할 수 없다. {@code 12/10}이 날짜인지 묻는 질문은 형태로 묻지만,
 * 저장하면 다음 메모의 횟수까지 확인 없이 날짜가 되므로 뺀다. "기록하지 않음"도 줄을 조용히 빠뜨리므로 저장하지 않는다.
 */
public final class NotationRules {

    private static final Set<String> SPACED = Set.of("WEIGHT_REPS_SETS", "WEIGHT_SETS_REPS", "REPS_PER_SET");
    private static final Set<String> MULTIPLIED = Set.of("WEIGHT_REPS_SETS", "WEIGHT_SETS_REPS");

    private static final Set<String> LISTED = Set.of("REPS_PER_SET", "WEIGHT_PER_SET");

    private static final Map<String, Set<String>> CHOICES = Map.ofEntries(
            Map.entry("SLASH_MEANING:N(/N)+", LISTED),
            Map.entry("SLASH_MEANING:N(,N)+", LISTED),
            Map.entry("SLASH_MEANING:N(-N)+", LISTED),
            Map.entry("NUMBER_ORDER:N N N", SPACED),
            Map.entry("NUMBER_ORDER:N~N~N", SPACED),
            Map.entry("NUMBER_ORDER:N×N×N", MULTIPLIED),
            Map.entry("NUMBER_ORDER:N×N×W",
                    Set.of("SETS_REPS_WEIGHT", "REPS_SETS_WEIGHT", "WEIGHT_REPS_SETS", "WEIGHT_SETS_REPS")),
            Map.entry("NUMBER_ORDER:W N N", SPACED),
            Map.entry("NUMBER_ORDER:W N~N", SPACED),
            Map.entry("NUMBER_ORDER:W N×N", MULTIPLIED),
            Map.entry("NUMBER_ORDER:N/N/N", Set.of("WEIGHT_REPS_SETS", "WEIGHT_SETS_REPS", "REPS_PER_SET", "WEIGHT_PER_SET")),
            Map.entry("NUMBER_ORDER:N N N( N)+", Set.of("REPS_PER_SET", "WEIGHT_THEN_REPS")),
            Map.entry("NUMBER_ORDER:N/N N/N", Set.of("WEIGHTS_REPS", "REPS_WEIGHTS", "PAIRS")),
            Map.entry("NUMBER_ORDER:N/N/N N/N/N", Set.of("WEIGHTS_REPS", "REPS_WEIGHTS")),
            Map.entry("NUMBER_ORDER:N×N(,N)+", Set.of("WEIGHT_THEN_REPS")),
            Map.entry("NUMBER_ORDER:W~W R", Set.of("EACH_WEIGHT", "LAST_WEIGHT")),
            Map.entry("NUMBER_ORDER:N+N", Set.of("REPS_PER_SET", "ONE_SET", "FIRST_ONLY")),
            Map.entry("NUMBER_ORDER:N+N(+N)+", Set.of("REPS_PER_SET", "ONE_SET")),
            Map.entry("NUMBER_ORDER:B N", Set.of("REPS", "WEIGHT")),
            Map.entry("NUMBER_ORDER:B N S", Set.of("REPS", "WEIGHT")),
            Map.entry("NUMBER_ORDER:R R S", Set.of("LAST_REPS", "ALL_REPS")),
            Map.entry("NUMBER_ORDER:R R 2S", Set.of("LAST_REPS", "ALL_REPS", "ONE_EACH")));

    /** 처음 보는 이름마다 묻는 질문. 뒤에 {@link ExerciseNames#normalize}한 이름이 붙는다 */
    private static final String NEW_EXERCISE = QuestionType.NEW_EXERCISE + ":";
    /** 이보다 긴 말은 종목 이름이라기보다 문장이라 저장하지 않는다 */
    private static final int MAX_NAME_LENGTH = 50;
    private static final Set<String> NEW_EXERCISE_CHOICES = Set.of("NEW", "PREVIOUS");

    private NotationRules() {
    }

    /** 이 질문의 답을 저장할 수 있는지 */
    public static boolean isSavable(String questionKey) {
        return CHOICES.containsKey(questionKey) || isNewExercise(questionKey);
    }

    /** 이 질문에 이 선택지를 저장할 수 있는지 */
    public static boolean isSavable(String questionKey, String choice) {
        return isSavable(questionKey)
                && (isNewExercise(questionKey) ? NEW_EXERCISE_CHOICES : CHOICES.get(questionKey)).contains(choice);
    }

    private static boolean isNewExercise(String questionKey) {
        String name = questionKey.startsWith(NEW_EXERCISE) ? questionKey.substring(NEW_EXERCISE.length()) : "";
        return !name.isEmpty() && name.length() <= MAX_NAME_LENGTH && name.equals(ExerciseNames.normalize(name));
    }
}
