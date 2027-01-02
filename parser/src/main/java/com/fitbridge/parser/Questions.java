package com.fitbridge.parser;

import com.fitbridge.parser.Question.Choice;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 메모를 해석하면서 나온 질문과 사용자의 답. 함께 해석하는 메모끼리 같이 쓴다. */
final class Questions {

    private static final Choice EXCLUDE = new Choice(Question.EXCLUDE, "기록하지 않음");
    private static final List<Choice> USE_BODY = List.of(new Choice("USE_BODY", "적힌 세트 그대로 기록"));

    private final Map<String, String> answers;
    private final Map<String, String> rules;
    private final Map<String, Asked> asked = new LinkedHashMap<>();

    Questions(Map<String, String> answers, Map<String, String> rules) {
        this.answers = answers;
        this.rules = rules;
    }

    /**
     * 질문을 등록하고 고른 답을 돌려준다. 이번에 답하지 않았으면 저장한 규칙을 쓴다.
     *
     * @return 선택지 값. 답과 규칙이 없거나 선택지에 없는 값이면 {@code null}
     */
    String ask(Line line, String key, QuestionType type, String sample, List<Choice> choices) {
        Asked question = asked.computeIfAbsent(key, newKey -> {
            List<Choice> all = new ArrayList<>(choices);
            all.add(EXCLUDE);
            String answer = validOrNull(all, answers.get(newKey));
            String rule = answer != null ? null : validOrNull(all, rules.get(newKey));
            return new Asked(type, message(type, sample), all, answer != null ? answer : rule, rule != null);
        });
        line.questionKeys.add(key);
        return question.selected;
    }

    /**
     * 적힌 세트 수나 합계가 실제 기록과 다를 때 어떻게 할지 묻고 답을 적용한다.
     *
     * @param targets 답이 적용되는 줄. 답하기 전에는 모두 기록하지 않는다
     * @param written 세트 수나 합계를 적은 줄
     */
    void askMismatch(List<Line> targets, Line written) {
        String key = QuestionType.COUNT_MISMATCH + ":" + written.memoId + ":" + written.number;
        String answer = null;
        for (Line line : targets) {
            answer = ask(line, key, QuestionType.COUNT_MISMATCH, null, USE_BODY);
        }
        if (answer == null) {
            targets.forEach(line -> line.review(QuestionType.COUNT_MISMATCH, key));
        } else if (answer.equals(Question.EXCLUDE)) {
            targets.forEach(Line::excludeByUser);
        }
    }

    /**
     * 위에 적은 세트를 몇 번 반복했다는 줄이 어디까지를 가리키는지 묻고 답을 적용한다.
     *
     * @param targets 한 세트씩 적은 줄
     */
    void askRepeated(List<Line> targets, Line written, int times) {
        String key = QuestionType.COUNT_MISMATCH + ":" + written.memoId + ":" + written.number;
        List<Choice> choices = List.of(new Choice("REPEAT", "표시한 줄을 모두 " + times + "세트로 기록"), USE_BODY.getFirst());
        String answer = null;
        for (Line line : concat(targets, written)) {
            answer = ask(line, key, QuestionType.COUNT_MISMATCH, null, choices);
        }
        if (answer == null) {
            concat(targets, written).forEach(line -> line.review(QuestionType.COUNT_MISMATCH, key));
            return;
        }
        if (answer.equals(Question.EXCLUDE)) {
            targets.forEach(Line::excludeByUser);
        } else if (answer.equals("REPEAT")) {
            for (Line line : targets) {
                line.sets = Collections.nCopies(times, line.sets.getFirst());
                line.decidedBy(evidence(key));
            }
        }
        written.exclude(LineKind.TOTAL, ReasonCode.TOTAL);
    }

    private static List<Line> concat(List<Line> lines, Line last) {
        List<Line> result = new ArrayList<>(lines);
        result.add(last);
        return result;
    }

    private static String validOrNull(List<Choice> choices, String answer) {
        return choices.stream().anyMatch(choice -> choice.value().equals(answer)) ? answer : null;
    }

    /** 답한 질문의 근거 */
    ResolvedBy evidence(String key) {
        return asked.get(key).byRule ? ResolvedBy.USER_RULE : ResolvedBy.ANSWER;
    }

    QuestionType type(String key) {
        return asked.get(key).type;
    }

    /** 질문을 처음 나온 줄 순서로 돌려준다. 적용할 줄이 없어진 질문은 뺀다. */
    List<Question> inLineOrder(List<Line> lines) {
        Map<String, List<LineRef>> refs = new LinkedHashMap<>();
        for (Line line : lines) {
            for (String key : line.questionKeys) {
                List<LineRef> targets = refs.computeIfAbsent(key, newKey -> new ArrayList<>());
                LineRef ref = new LineRef(line.memoId, line.number);
                // 한 줄에 여러 종목을 적었으면 같은 줄이 이어서 나온다.
                if (targets.isEmpty() || !targets.getLast().equals(ref)) {
                    targets.add(ref);
                }
            }
        }
        List<Question> result = new ArrayList<>();
        refs.forEach((key, targets) -> {
            Asked question = asked.get(key);
            result.add(new Question(key, question.type, question.message, targets, question.choices,
                    question.selected, question.byRule));
        });
        return result;
    }

    private static String message(QuestionType type, String sample) {
        return switch (type) {
            case NUMBER_ORDER -> "'" + sample + "'의 숫자는 각각 무엇을 뜻하나요?";
            case SLASH_MEANING -> "'" + sample + "'의 숫자는 무엇을 뜻하나요?";
            case TRAILING_WEIGHT -> "마지막에 적힌 '" + sample + "'을 앞의 세트에 모두 적용할까요?";
            case REST_OUTCOME -> "실패 표시가 없는 나머지 시도는 성공했나요?";
            case COUNT_MISMATCH -> "적힌 세트 수나 합계가 실제 기록과 다릅니다. 어떻게 할까요?";
            case MISSING_YEAR -> "'" + sample + "'은 몇 년인가요?";
            case DATE_ORDER -> "'" + sample + "'은 어떤 순서로 적은 날짜인가요?";
            case MISSING_MONTH -> "'" + sample + "'은 언제인가요?";
            case SET_NUMBER -> "'" + sample + "'는 순서인가요, 세트 수인가요?";
            case LAST_SET -> "'" + sample + "' 줄은 앞에 적은 세트에 들어 있나요, 더 한 세트인가요?";
            case NEW_EXERCISE -> "'" + sample + "' 줄은 새 종목인가요, 앞 종목의 세트인가요?";
            case TIME_FORMAT -> "'" + sample + "'은 어떤 시간인가요?";
            case SAME_DAY_SESSION -> "'" + sample + "'이 두 번 나옵니다. 따로 한 운동인가요?";
        };
    }

    private record Asked(QuestionType type, String message, List<Choice> choices, String selected, boolean byRule) {
    }
}
