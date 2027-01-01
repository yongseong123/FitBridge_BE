package com.fitbridge.api.imports;

import java.time.LocalDate;
import java.util.List;

import com.fitbridge.api.rules.RuleSet;
import com.fitbridge.api.rules.RuleType;
import com.fitbridge.api.workouts.Totals;
import com.fitbridge.api.workouts.WeightItem;
import com.fitbridge.parser.BodyPart;
import com.fitbridge.parser.Exercise;
import com.fitbridge.parser.LineKind;
import com.fitbridge.parser.MemoLine;
import com.fitbridge.parser.NotationRules;
import com.fitbridge.parser.ParsedMemo;
import com.fitbridge.parser.Question;
import com.fitbridge.parser.QuestionType;
import com.fitbridge.parser.ReasonCode;
import com.fitbridge.parser.ResolvedBy;
import com.fitbridge.parser.SetOutcome;
import com.fitbridge.parser.Verdict;
import com.fitbridge.parser.WeeklySummary;
import com.fitbridge.parser.WorkoutMemoParser;
import com.fitbridge.parser.WorkoutSession;
import com.fitbridge.parser.WorkoutSet;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 해석 결과. {@code parser}가 돌려준 값을 옮겨 담기만 하고 다시 해석하지 않는다.
 *
 * @param changes             저장된 기록과 비교한 결과. 로그인하지 않았으면 비어 있다
 * @param unassignedLineCount 확인하거나 고쳐야 하지만 날짜를 알 수 없어 어느 주에도 넣지 못한 줄 수
 */
record PreviewResponse(
        String parserVersion,
        List<ParsedDocument> documents,
        List<Session> sessions,
        List<QuestionItem> questions,
        List<Week> weeks,
        List<SessionChange> changes,
        int unassignedLineCount) {

    static PreviewResponse of(List<Document> documents, ParsedMemo memo, RuleSet rules, List<SessionChange> changes) {
        return new PreviewResponse(
                WorkoutMemoParser.VERSION,
                documents.stream().map(document -> ParsedDocument.of(document.documentId(), memo)).toList(),
                memo.sessions().stream().map(session -> Session.of(session, rules)).toList(),
                memo.questions().stream().map(QuestionItem::of).toList(),
                WeeklySummary.of(memo).stream().map(Week::of).toList(),
                changes,
                (int) memo.lines().stream()
                        .filter(line -> line.date() == null && line.verdict().isUnresolved())
                        .count());
    }

    record ParsedDocument(String documentId, List<ParsedLine> lines) {

        static ParsedDocument of(String documentId, ParsedMemo memo) {
            return new ParsedDocument(documentId, memo.lines().stream()
                    .filter(line -> line.memoId().equals(documentId)).map(ParsedLine::of).toList());
        }
    }

    /** @param leftOut 기록하지 않고 떼어 낸 말. {@code RPE 8}, {@code (힘들었음)} */
    record ParsedLine(
            int number,
            String text,
            LineKind kind,
            Verdict verdict,
            @Schema(nullable = true) Reason reason,
            @Schema(nullable = true) String questionKey,
            List<String> leftOut) {

        static ParsedLine of(MemoLine line) {
            Reason reason = line.reason() == null ? null : new Reason(line.reason(), line.reason().message());
            return new ParsedLine(line.number(), line.text(), line.kind(), line.verdict(), reason, line.questionKey(),
                    line.leftOut());
        }
    }

    record Reason(ReasonCode code, String message) {
    }

    record Session(String sessionKey, LocalDate date, int sequence, List<ExerciseItem> exercises) {

        static Session of(WorkoutSession session, RuleSet rules) {
            return new Session(session.key(), session.date(), session.sequence(),
                    session.exercises().stream().map(exercise -> ExerciseItem.of(exercise, rules)).toList());
        }
    }

    /**
     * @param documentId   이 종목이 적힌 메모. 다른 메모의 기록과 합쳤으면 {@code sessionKey}의 메모와 다를 수 있다
     * @param standardName 표준 종목 이름. 모르는 종목이면 {@code null}
     * @param bodyPart     사용자가 정했거나 종목 이름으로 아는 부위. 모르면 {@code null}
     * @param titlePart    이 종목 위에 적힌 부위 제목. 부위를 고를 때 제안하는 값이며 통계에는 쓰지 않는다
     */
    record ExerciseItem(
            String documentId, String name, @Schema(nullable = true) String standardName,
            @Schema(nullable = true) BodyPart bodyPart, @Schema(nullable = true) BodyPart titlePart, List<SetItem> sets) {

        static ExerciseItem of(Exercise exercise, RuleSet rules) {
            return new ExerciseItem(exercise.memoId(), exercise.name(), exercise.standardName(),
                    rules.bodyPart(exercise), exercise.titlePart(),
                    exercise.sets().stream().map(SetItem::of).toList());
        }
    }

    record SetItem(
            int lineNumber,
            SetOutcome outcome,
            @Schema(nullable = true) Integer reps,
            @Schema(nullable = true) Integer durationSeconds,
            @Schema(nullable = true) Integer distanceMeters,
            @Schema(nullable = true) WeightItem weight,
            boolean warmup,
            ResolvedBy resolvedBy) {

        static SetItem of(WorkoutSet set) {
            WeightItem weight = set.weight() == null ? null : new WeightItem(set.weight().value(), set.weight().unit());
            return new SetItem(set.lineNumber(), set.outcome(), set.reps(), set.durationSeconds(),
                    set.distanceMeters(), weight,
                    set.warmup(), set.resolvedBy());
        }
    }

    /**
     * @param selectedByRule 이번에 답하지 않고 저장한 규칙으로 골랐는지
     * @param rule           답을 규칙으로 저장할 때 보낼 값. 저장할 수 없는 질문이면 {@code null}
     */
    record QuestionItem(
            String questionKey,
            QuestionType type,
            String message,
            List<LineRef> lines,
            List<Choice> choices,
            @Schema(nullable = true) String selected,
            boolean selectedByRule,
            @Schema(nullable = true) RuleScope rule) {

        static QuestionItem of(Question question) {
            return new QuestionItem(question.key(), question.type(), question.message(),
                    question.lines().stream().map(line -> new LineRef(line.memoId(), line.number())).toList(),
                    question.choices().stream().map(choice -> new Choice(choice.value(), choice.label())).toList(),
                    question.selected(), question.byRule(), RuleScope.of(question.key()));
        }
    }

    record RuleScope(RuleType ruleType, String scopeKey) {

        static RuleScope of(String questionKey) {
            if (!NotationRules.isSavable(questionKey)) {
                return null;
            }
            String[] parts = questionKey.split(":", 2);
            return new RuleScope(RuleType.valueOf(parts[0]), parts[1]);
        }
    }

    record LineRef(String documentId, int number) {
    }

    record Choice(String value, String label) {
    }

    /** 월요일부터 일요일까지의 합계. 워밍업 세트는 합계에 포함하고 개수를 따로 알린다. */
    record Week(LocalDate start, LocalDate end, Totals totals, Exclusions exclusions) {

        static Week of(WeeklySummary week) {
            var summary = week.summary();
            return new Week(week.start(), week.end(),
                    Totals.of(summary),
                    new Exclusions(summary.setsWithoutVolume(), summary.unknownOutcomeSets(), week.unresolvedLines()));
        }
    }

    record Exclusions(int setsWithoutVolume, int unknownOutcomeSets, int unresolvedLines) {
    }
}
