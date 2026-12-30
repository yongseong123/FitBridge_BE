package com.fitbridge.api.imports;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.fitbridge.api.common.ApiException;
import com.fitbridge.api.common.DateRange;
import com.fitbridge.api.rules.RuleSet;
import com.fitbridge.parser.Memo;
import com.fitbridge.parser.ParsedMemo;
import com.fitbridge.parser.TooManySetsException;
import com.fitbridge.parser.WorkoutMemoParser;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/** 요청의 메모와 답을 {@code parser}에 넘긴다. 미리보기와 저장이 같은 방법으로 해석하게 한다. */
@Component
class MemoInterpreter {

    private final WorkoutMemoParser parser = new WorkoutMemoParser();

    ParsedMemo interpret(List<Document> documents, LocalDate referenceDate, List<Answer> answers, RuleSet rules) {
        Map<String, String> choices = new HashMap<>();
        answers.forEach(answer -> choices.put(answer.questionKey(), answer.choice()));
        List<Memo> memos = documents.stream()
                .map(document -> new Memo(document.documentId(), document.content())).toList();
        try {
            return parser.parse(memos, DateRange.requireSupported(referenceDate), choices, rules.toUserRules());
        } catch (TooManySetsException e) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "TOO_MANY_SETS", e.getMessage());
        }
    }
}
