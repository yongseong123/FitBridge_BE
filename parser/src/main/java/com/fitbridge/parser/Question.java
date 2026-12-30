package com.fitbridge.parser;

import java.util.List;

/**
 * 사용자에게 확인받을 질문. 이미 답한 질문도 되돌릴 수 있도록 결과에 남긴다.
 *
 * @param key         답을 보낼 때 그대로 돌려주는 값
 * @param type        질문 종류
 * @param message     질문 문장
 * @param lines       답이 적용되는 줄
 * @param choices     선택지
 * @param selected    고른 선택지 값. 아직 답하지 않았으면 {@code null}
 * @param byRule      이번에 답하지 않고 저장한 규칙으로 골랐는지
 */
public record Question(
        String key,
        QuestionType type,
        String message,
        List<LineRef> lines,
        List<Choice> choices,
        String selected,
        boolean byRule) {

    /** 모든 질문에 있는 "기록하지 않음" 선택지. */
    public static final String EXCLUDE = "EXCLUDE";

    public Question {
        lines = List.copyOf(lines);
        choices = List.copyOf(choices);
    }

    /** 질문 문장과 선택지에는 메모에 적힌 숫자가 들어가므로 뺀다. */
    @Override
    public String toString() {
        return "Question[type=" + type + ", lines=" + lines + ", selected=" + selected + "]";
    }

    /** 선택지 하나. */
    public record Choice(String value, String label) {
    }
}
