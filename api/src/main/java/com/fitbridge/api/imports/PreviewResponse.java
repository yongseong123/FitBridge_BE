package com.fitbridge.api.imports;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import com.fitbridge.parser.Exercise;
import com.fitbridge.parser.LineKind;
import com.fitbridge.parser.MemoLine;
import com.fitbridge.parser.ParsedMemo;
import com.fitbridge.parser.Question;
import com.fitbridge.parser.QuestionType;
import com.fitbridge.parser.ReasonCode;
import com.fitbridge.parser.ResolvedBy;
import com.fitbridge.parser.SetOutcome;
import com.fitbridge.parser.Verdict;
import com.fitbridge.parser.WeeklySummary;
import com.fitbridge.parser.Weight;
import com.fitbridge.parser.WorkoutMemoParser;
import com.fitbridge.parser.WorkoutSession;
import com.fitbridge.parser.WorkoutSet;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 해석 결과. {@code parser}가 돌려준 값을 옮겨 담기만 하고 다시 해석하지 않는다.
 *
 * @param unassignedLineCount 확인하거나 고쳐야 하지만 날짜를 알 수 없어 어느 주에도 넣지 못한 줄 수
 */
record PreviewResponse(
        String parserVersion,
        List<ParsedDocument> documents,
        List<Session> sessions,
        List<QuestionItem> questions,
        List<Week> weeks,
        int unassignedLineCount) {

    static PreviewResponse of(String documentId, ParsedMemo memo) {
        return new PreviewResponse(
                WorkoutMemoParser.VERSION,
                List.of(new ParsedDocument(documentId, memo.lines().stream().map(ParsedLine::of).toList())),
                memo.sessions().stream().map(Session::of).toList(),
                memo.questions().stream().map(question -> QuestionItem.of(documentId, question)).toList(),
                WeeklySummary.of(memo).stream().map(Week::of).toList(),
                (int) memo.lines().stream()
                        .filter(line -> line.date() == null && line.verdict().isUnresolved())
                        .count());
    }

    record ParsedDocument(String documentId, List<ParsedLine> lines) {
    }

    record ParsedLine(
            int number,
            String text,
            LineKind kind,
            Verdict verdict,
            @Schema(nullable = true) Reason reason,
            @Schema(nullable = true) String questionKey) {

        static ParsedLine of(MemoLine line) {
            Reason reason = line.reason() == null ? null : new Reason(line.reason(), line.reason().message());
            return new ParsedLine(line.number(), line.text(), line.kind(), line.verdict(), reason, line.questionKey());
        }
    }

    record Reason(ReasonCode code, String message) {
    }

    record Session(String sessionKey, LocalDate date, int sequence, List<ExerciseItem> exercises) {

        static Session of(WorkoutSession session) {
            return new Session(session.key(), session.date(), session.sequence(),
                    session.exercises().stream().map(ExerciseItem::of).toList());
        }
    }

    record ExerciseItem(String name, List<SetItem> sets) {

        static ExerciseItem of(Exercise exercise) {
            return new ExerciseItem(exercise.name(), exercise.sets().stream().map(SetItem::of).toList());
        }
    }

    record SetItem(
            int lineNumber,
            SetOutcome outcome,
            @Schema(nullable = true) Integer reps,
            @Schema(nullable = true) Integer durationSeconds,
            @Schema(nullable = true) WeightItem weight,
            boolean warmup,
            ResolvedBy resolvedBy) {

        static SetItem of(WorkoutSet set) {
            WeightItem weight = set.weight() == null ? null : new WeightItem(set.weight().value(), set.weight().unit());
            return new SetItem(set.lineNumber(), set.outcome(), set.reps(), set.durationSeconds(), weight,
                    set.warmup(), set.resolvedBy());
        }
    }

    record WeightItem(BigDecimal value, Weight.Unit unit) {
    }

    record QuestionItem(
            String questionKey,
            QuestionType type,
            String message,
            List<LineRef> lines,
            List<Choice> choices,
            @Schema(nullable = true) String selected) {

        static QuestionItem of(String documentId, Question question) {
            return new QuestionItem(question.key(), question.type(), question.message(),
                    question.lines().stream().map(line -> new LineRef(line.memoId(), line.number())).toList(),
                    question.choices().stream().map(choice -> new Choice(choice.value(), choice.label())).toList(),
                    question.selected());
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
                    new Totals(summary.workoutDays(), summary.successfulSets(), summary.successfulReps(),
                            summary.failedAttempts(), summary.volumeKg(), summary.warmupSets()),
                    new Exclusions(summary.setsWithoutVolume(), summary.unknownOutcomeSets(), week.unresolvedLines()));
        }
    }

    record Totals(
            int workoutDays, int successfulSets, int successfulReps, int failedAttempts, BigDecimal volumeKg, int warmupSets) {
    }

    record Exclusions(int setsWithoutVolume, int unknownOutcomeSets, int unresolvedLines) {
    }
}
