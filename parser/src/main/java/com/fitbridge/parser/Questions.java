package com.fitbridge.parser;

import com.fitbridge.parser.Question.Choice;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 메모를 해석하면서 나온 질문과 사용자의 답. */
final class Questions {

    private static final Choice EXCLUDE = new Choice(Question.EXCLUDE, "기록하지 않음");

    private final Map<String, String> answers;
    private final Map<String, Asked> asked = new LinkedHashMap<>();

    Questions(Map<String, String> answers) {
        this.answers = answers;
    }

    /**
     * 질문을 등록하고 고른 답을 돌려준다.
     *
     * @return 선택지 값. 답하지 않았거나 선택지에 없는 답이면 {@code null}
     */
    String ask(Line line, String key, QuestionType type, String sample, List<Choice> choices) {
        Asked question = asked.computeIfAbsent(key, newKey -> {
            List<Choice> all = new ArrayList<>(choices);
            all.add(EXCLUDE);
            String answer = answers.get(newKey);
            boolean valid = all.stream().anyMatch(choice -> choice.value().equals(answer));
            return new Asked(type, message(type, sample), all, valid ? answer : null);
        });
        line.questionKeys.add(key);
        return question.selected;
    }

    QuestionType type(String key) {
        return asked.get(key).type;
    }

    /** 질문을 처음 나온 줄 순서로 돌려준다. 적용할 줄이 없어진 질문은 뺀다. */
    List<Question> inLineOrder(List<Line> lines) {
        Map<String, List<Integer>> lineNumbers = new LinkedHashMap<>();
        for (Line line : lines) {
            for (String key : line.questionKeys) {
                lineNumbers.computeIfAbsent(key, newKey -> new ArrayList<>()).add(line.number);
            }
        }
        List<Question> result = new ArrayList<>();
        lineNumbers.forEach((key, numbers) -> {
            Asked question = asked.get(key);
            result.add(new Question(key, question.type, question.message, numbers, question.choices, question.selected));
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
            case SAME_DAY_SESSION -> "'" + sample + "'이 두 번 나옵니다. 따로 한 운동인가요?";
        };
    }

    private record Asked(QuestionType type, String message, List<Choice> choices, String selected) {
    }
}
