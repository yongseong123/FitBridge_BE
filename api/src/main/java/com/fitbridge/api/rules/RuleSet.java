package com.fitbridge.api.rules;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.fitbridge.parser.BodyPart;
import com.fitbridge.parser.Exercise;
import com.fitbridge.parser.ExerciseNames;
import com.fitbridge.parser.UserRules;

/** 한 사용자가 저장한 모든 규칙. */
public record RuleSet(List<Rule> rules) {

    public static final RuleSet EMPTY = new RuleSet(List.of());

    public UserRules toUserRules() {
        Map<String, String> choices = new HashMap<>();
        Map<String, String> aliases = new HashMap<>();
        for (Rule rule : rules) {
            if (rule.ruleType() == RuleType.EXERCISE_ALIAS) {
                aliases.put(rule.scopeKey(), rule.choice());
            } else if (!rule.ruleType().isForExercise()) {
                choices.put(rule.questionKey(), rule.choice());
            }
        }
        return new UserRules(choices, aliases);
    }

    /** 표기의 해석을 뺀 종목 별칭 */
    public RuleSet aliases() {
        return new RuleSet(rules.stream().filter(rule -> rule.ruleType() == RuleType.EXERCISE_ALIAS).toList());
    }

    public Optional<Rule> forQuestion(String questionKey) {
        return rules.stream()
                .filter(rule -> !rule.ruleType().isForExercise() && rule.questionKey().equals(questionKey))
                .findFirst();
    }

    /**
     * 사용자가 정한 부위를 먼저 쓰고, 없으면 종목 사전에서 찾는다.
     *
     * @return 부위를 모르는 종목이면 {@code null}
     */
    public BodyPart bodyPart(Exercise exercise) {
        String name = exercise.displayName();
        return find(RuleType.EXERCISE_BODY_PART, name).map(rule -> BodyPart.valueOf(rule.choice()))
                .orElseGet(() -> ExerciseNames.bodyPart(name));
    }

    public Optional<Rule> forExercise(String name) {
        return find(RuleType.EXERCISE_ALIAS, name);
    }

    private Optional<Rule> find(RuleType type, String name) {
        String normalized = ExerciseNames.normalize(name);
        return rules.stream()
                .filter(rule -> rule.ruleType() == type
                        && ExerciseNames.normalize(rule.scopeKey()).equals(normalized))
                .findFirst();
    }
}
