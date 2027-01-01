package com.fitbridge.parser;

import com.fitbridge.parser.LineContent.Entry.Link;
import com.fitbridge.parser.Question.Choice;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

/**
 * {@code 왼손 12kg 10회}, {@code 오른손 12kg 10회}처럼 한쪽씩 나눠 적은 줄을 한 세트로 묶는다.
 *
 * <p>{@code 좌 10 우 10}을 한 세트로 읽는 것과 기준이 같다. 양쪽의 값이 다르면 어느 쪽으로 기록할지 묻는다.
 */
final class SideLines {

    static final List<Choice> CHOICES = List.of(
            new Choice("LEFT", "왼쪽 기록으로 저장"), new Choice("RIGHT", "오른쪽 기록으로 저장"));
    static final String SAMPLE = "왼쪽, 오른쪽";

    private SideLines() {
    }

    /** @param entries 중량까지 정한 한 종목의 줄 */
    static void join(List<Line> entries, Questions questions) {
        int start = 0;
        while (start < entries.size()) {
            int end = start;
            while (end < entries.size() && entries.get(end).entry().link().isSide()) {
                end++;
            }
            if (end > start) {
                joinBlock(entries.subList(start, end), questions);
            }
            start = end + 1;
        }
    }

    private static void joinBlock(List<Line> block, Questions questions) {
        List<Line> lefts = block.stream().filter(line -> line.entry().link() == Link.LEFT).toList();
        List<Line> rights = block.stream().filter(line -> line.entry().link() == Link.RIGHT).toList();
        if (lefts.isEmpty() || rights.isEmpty()) {
            return;
        }
        Line waiting = block.stream().filter(line -> line.verdict() == Verdict.REVIEW).findFirst().orElse(null);
        boolean readable = lefts.size() == rights.size()
                && block.stream().allMatch(line -> line.verdict() == Verdict.READY && !line.sets.isEmpty());
        if (waiting != null || !readable) {
            for (Line line : block) {
                if (line.verdict() == Verdict.READY && waiting != null) {
                    line.waitFor(waiting);
                } else if (line.verdict() == Verdict.READY) {
                    line.reject(ReasonCode.UNKNOWN_NOTATION);
                }
            }
            return;
        }
        List<Line> order = new ArrayList<>(block);
        IntStream.range(0, lefts.size()).forEach(i -> joinPair(lefts.get(i), rights.get(i), order, questions));
    }

    private static void joinPair(Line left, Line right, List<Line> order, Questions questions) {
        Line earlier = order.indexOf(left) < order.indexOf(right) ? left : right;
        Line later = earlier == left ? right : left;
        if (isSame(left.sets, right.sets)) {
            drop(later);
            return;
        }
        String key = QuestionType.NUMBER_ORDER + ":" + earlier.memoId + ":" + earlier.number;
        String answer = null;
        for (Line line : List.of(earlier, later)) {
            answer = questions.ask(line, key, QuestionType.NUMBER_ORDER, SAMPLE, CHOICES);
        }
        if (answer == null) {
            List.of(earlier, later).forEach(line -> line.review(QuestionType.NUMBER_ORDER, key));
        } else if (answer.equals(Question.EXCLUDE)) {
            List.of(earlier, later).forEach(Line::excludeByUser);
        } else {
            drop(answer.equals("LEFT") ? right : left);
        }
    }

    /** 반대쪽과 한 세트라서 따로 세지 않는 줄. 조용히 버리지 않고 저장하지 않는 말로 알린다. */
    private static void drop(Line line) {
        line.sets = List.of();
        line.leaveOutAll(LineReader.normalize(line.text) + " (반대쪽과 한 세트)");
    }

    static boolean isSame(List<WorkoutSet> a, List<WorkoutSet> b) {
        return a.size() == b.size() && IntStream.range(0, a.size()).allMatch(i -> withoutLine(a.get(i)).equals(withoutLine(b.get(i))));
    }

    private static WorkoutSet withoutLine(WorkoutSet set) {
        Weight weight = set.weight() == null ? null : new Weight(set.weight().value().stripTrailingZeros(), set.weight().unit());
        return new WorkoutSet(0, set.outcome(), set.reps(), set.durationSeconds(), set.distanceMeters(), weight,
                set.warmup(), ResolvedBy.EXPLICIT);
    }
}
