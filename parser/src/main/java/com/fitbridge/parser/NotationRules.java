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

    private static final Map<String, Set<String>> CHOICES = Map.of(
            "SLASH_MEANING:N(/N)+", Set.of("REPS_PER_SET", "WEIGHT_PER_SET"),
            "NUMBER_ORDER:N N N", SPACED,
            "NUMBER_ORDER:N~N~N", SPACED,
            "NUMBER_ORDER:N×N×N", MULTIPLIED,
            "NUMBER_ORDER:W N N", SPACED,
            "NUMBER_ORDER:W N~N", SPACED,
            "NUMBER_ORDER:W N×N", MULTIPLIED);

    private NotationRules() {
    }

    /** 이 질문의 답을 저장할 수 있는지 */
    public static boolean isSavable(String questionKey) {
        return CHOICES.containsKey(questionKey);
    }

    /** 이 질문에 이 선택지를 저장할 수 있는지 */
    public static boolean isSavable(String questionKey, String choice) {
        return isSavable(questionKey) && CHOICES.get(questionKey).contains(choice);
    }
}
