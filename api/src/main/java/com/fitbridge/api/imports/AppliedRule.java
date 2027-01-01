package com.fitbridge.api.imports;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.fitbridge.api.rules.Rule;
import com.fitbridge.api.rules.RuleSet;
import com.fitbridge.parser.ParsedMemo;
import com.fitbridge.parser.Question;
import com.fitbridge.parser.QuestionType;

/** 나중에 결과를 설명할 수 있도록 고른 답과 규칙의 버전만 남긴다. 메모에 적은 이름은 넣지 않는다. */
record AppliedRule(String questionKey, String choice, Long ruleId, Integer ruleVersion) {

    static List<AppliedRule> of(ParsedMemo memo, RuleSet ruleSet) {
        List<AppliedRule> applied = new ArrayList<>();
        memo.questions().stream()
                .filter(question -> question.selected() != null)
                .forEach(question -> applied.add(of(question, ruleSet.forQuestion(question.key()))));
        memo.sessions().stream()
                .flatMap(session -> session.exercises().stream())
                .flatMap(exercise -> ruleSet.forExercise(exercise.name()).stream())
                .distinct()
                .forEach(alias -> applied.add(new AppliedRule(null, null, alias.id(), alias.version())));
        return applied;
    }

    private static AppliedRule of(Question question, Optional<Rule> rule) {
        Optional<Rule> used = rule.filter(saved -> saved.choice().equals(question.selected()));
        String key = question.type() == QuestionType.NEW_EXERCISE ? question.type().name() : question.key();
        return new AppliedRule(key, question.selected(),
                used.map(Rule::id).orElse(null), used.map(Rule::version).orElse(null));
    }
}
