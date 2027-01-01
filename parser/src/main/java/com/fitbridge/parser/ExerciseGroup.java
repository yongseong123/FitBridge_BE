package com.fitbridge.parser;

import com.fitbridge.parser.LineContent.Entry;
import com.fitbridge.parser.LineContent.Entry.Link;
import com.fitbridge.parser.LineContent.Total;
import com.fitbridge.parser.Question.Choice;
import com.fitbridge.parser.Reading.Ambiguous;
import com.fitbridge.parser.Reading.Heading;
import com.fitbridge.parser.Reading.SetValue;
import com.fitbridge.parser.Reading.Sets;
import com.fitbridge.parser.Reading.Unreadable;
import com.fitbridge.parser.Reading.WrittenWeight;
import com.fitbridge.parser.Weight.Unit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

/** 이어서 적은 같은 종목의 줄. 중량과 단위는 이 안에서만 이어받는다. */
final class ExerciseGroup {

    /** 이 종목의 중량은 든 무게가 아니라 도와준 무게다 */
    private static final Pattern ASSISTED = Pattern.compile("어시스트|assist|보조(?!\\s*운동)", Pattern.CASE_INSENSITIVE);
    /** 맨몸으로 하는 종목에서는 {@code -20kg}의 {@code -}가 목록 기호가 아니라 도와준 무게일 수 있다 */
    private static final Pattern BODYWEIGHT = Pattern.compile("풀\\s*업|턱걸이|친\\s*업|딥스|pull\\s*-?up|chin\\s*-?up|dips", Pattern.CASE_INSENSITIVE);
    private static final Pattern MAYBE_NEGATIVE = Pattern.compile("^-\\d");

    final String name;
    /** 이 종목 위에 적힌 부위 제목. 없으면 {@code null} */
    final BodyPart titlePart;
    /** 세트를 적은 줄 */
    final List<Line> entries = new ArrayList<>();
    /** 종목 이름만 적은 줄. 없으면 {@code null} */
    Line title;
    /** 이 종목의 줄 사이에 빈 줄이 있는지 */
    boolean spaced;
    /** 이 종목의 세트를 모두 찾았는지. 어느 종목의 것인지 확인하지 못한 줄이 아래에 있으면 합계를 비교하지 않는다 */
    boolean complete = true;

    private final Map<Line, Reading> readings = new HashMap<>();
    private Unit unit;
    /** 앞 줄의 세트 수만 적은 줄. 없으면 {@code null} */
    private Line countLine;

    ExerciseGroup(String name, BodyPart titlePart) {
        this.name = name;
        this.titlePart = titlePart;
    }

    void add(Line line) {
        spaced |= line.afterBlank && (title != null || !entries.isEmpty());
        entries.add(line);
    }

    void resolve(Questions questions, String memoId) {
        Set<Unit> units = EnumSet.noneOf(Unit.class);
        entries.forEach(line -> units.addAll(line.entry().units()));
        unit = units.size() == 1 ? units.iterator().next() : null;

        int numbered = countNumberedSets();
        for (Line line : entries) {
            Entry entry = line.entry();
            if (entry.link() == Link.REPEAT) {
                repeat(line, numbered, questions, memoId);
                continue;
            }
            boolean assistedWeight = entry.hasWeight() && (ASSISTED.matcher(name).find()
                    || BODYWEIGHT.matcher(name).find() && MAYBE_NEGATIVE.matcher(LineReader.normalize(line.text)).find());
            Reading reading = assistedWeight ? SetReader.UNKNOWN : withoutSetNumber(entry, numbered);
            readings.put(line, answer(line, reading, questions, memoId));
        }
        rejectMixedMeasures();
        repeatLastSet();
        List<Line> withoutWeight = new ArrayList<>();
        Line trailing = findTrailingWeight(withoutWeight);
        assignWeights();
        if (trailing != null) {
            askTrailingWeight(trailing, withoutWeight, questions, memoId);
        }
        entries.forEach(line -> askLastSet(line, questions));
        SideLines.join(entries, questions);
        checkDeclaredSets(questions);
    }

    /** {@code 동일}은 앞 줄이 한 세트일 때만 그 세트를 한 번 더 한 것으로 읽는다. 여러 세트면 몇 세트를 더 했는지 알 수 없다. */
    private void repeat(Line line, int numbered, Questions questions, String memoId) {
        int index = entries.indexOf(line);
        Line before = index == 0 ? null : entries.get(index - 1);
        if (before != null && before.verdict() == Verdict.REVIEW) {
            line.waitFor(LineKind.SET, before);
            readings.put(line, readings.get(before));
        } else if (before != null && before.verdict() == Verdict.READY && readings.get(before) instanceof Sets sets
                && sets.values().size() == 1 && sets.values().getFirst().outcome() == SetOutcome.SUCCESS
                && !before.entry().warmup() && !before.entry().link().isSide()) {
            line.decidedBy(ResolvedBy.GROUP);
            if (before.evidence() != null) {
                line.decidedBy(before.evidence());
            }
            Integer number = line.entry().setNumber();
            Reading reading = number == null ? sets
                    : withoutSetNumber(new Sets(Collections.nCopies(number, sets.values().getFirst())), sets, number, numbered);
            readings.put(line, answer(line, number != null && numbered < 2 ? SetReader.UNKNOWN : reading, questions, memoId));
        } else {
            reject(line, ReasonCode.UNKNOWN_NOTATION);
        }
    }

    /** {@code 60kg 10회 3세트} 다음 줄의 {@code 마지막 세트 8회}는 세 세트 중 마지막일 수도, 한 세트 더 한 것일 수도 있다. */
    private void askLastSet(Line line, Questions questions) {
        int index = entries.indexOf(line);
        if (line.entry().link() != Link.LAST || index == 0 || line.verdict() != Verdict.READY || line.sets.isEmpty()) {
            return;
        }
        Line before = entries.get(index - 1);
        int count = line.sets.size();
        if (before.verdict() != Verdict.READY || before.sets.size() <= count) {
            return;
        }
        String key = QuestionType.LAST_SET + ":" + line.memoId + ":" + line.number;
        String answer = null;
        for (Line target : List.of(before, line)) {
            answer = questions.ask(target, key, QuestionType.LAST_SET, LineReader.normalize(line.text), lastSetChoices(before.sets.size(), count));
        }
        if (answer == null) {
            List.of(before, line).forEach(target -> target.review(QuestionType.LAST_SET, key));
        } else if (answer.equals(Question.EXCLUDE)) {
            List.of(before, line).forEach(Line::excludeByUser);
        } else if (answer.equals("INCLUDED")) {
            before.sets = before.sets.subList(0, before.sets.size() - count);
        }
    }

    static List<Choice> lastSetChoices(int sets, int last) {
        return List.of(new Choice("INCLUDED", "앞에 적은 " + sets + "세트 중 마지막 " + last + "세트 (모두 " + sets + "세트)"),
                new Choice("ADDED", last + "세트 더 (모두 " + (sets + last) + "세트)"));
    }

    /** @return {@code 1세트}부터 빠짐없이 이어지면 마지막 번호, 이어지지 않으면 -1, 1세트로 시작하지 않으면 0 */
    private int countNumberedSets() {
        List<Integer> numbers = entries.stream().map(line -> line.entry().setNumber()).filter(number -> number != null).toList();
        if (!numbers.contains(1)) {
            return 0;
        }
        return numbers.equals(IntStream.rangeClosed(1, numbers.size()).boxed().toList()) ? numbers.size() : -1;
    }

    /**
     * {@code 1세트}, {@code 2세트}, {@code 3세트}로 이어지면 순번이다. 2세트까지만 있으면 둘째 줄이 두 세트일 수도 있어 묻는다.
     */
    private static Reading withoutSetNumber(Entry entry, int numbered) {
        return entry.setNumber() == null ? entry.reading()
                : withoutSetNumber(entry.reading(), entry.unnumbered(), entry.setNumber(), numbered);
    }

    /**
     * @param counted 앞의 숫자를 세트 수로 본 해석
     * @param ordered 앞의 숫자를 순번으로 본 해석
     */
    private static Reading withoutSetNumber(Reading counted, Reading ordered, int number, int numbered) {
        if (numbered == 0 || numbered == 1) {
            return counted;
        }
        if (numbered > 2) {
            return ordered;
        }
        if (numbered < 0) {
            return number > 1 ? SetReader.UNKNOWN : counted;
        }
        Map<Choice, Reading> options = new LinkedHashMap<>();
        options.put(new Choice("ORDER", "첫째, 둘째 세트 (순서)"), ordered);
        options.put(new Choice("COUNT", "한 세트, 두 세트 (세트 수)"), counted);
        return new Ambiguous(QuestionType.SET_NUMBER, "1세트, 2세트", Ambiguous.Scope.EXERCISE, "N세트", options);
    }

    /**
     * {@code 60kg 10회} 다음 줄에 {@code 3세트}만 있으면 앞 줄을 세 번 한 것이다.
     * 앞에 세 세트가 이미 있으면 합계이고, 뒤에 세트가 더 있으면 어느 세트의 것인지 알 수 없어 건드리지 않는다.
     */
    private void repeatLastSet() {
        if (entries.size() < 2) {
            return;
        }
        Line last = entries.getLast();
        if (!(readings.get(last) instanceof Heading count) || count.weight() != null
                || entries.subList(0, entries.size() - 1).stream().anyMatch(line -> readings.get(line) instanceof Ambiguous
                        || readings.get(line) instanceof Unreadable)) {
            return;
        }
        List<Line> earlier = entries.stream().filter(line -> readings.get(line) instanceof Sets).toList();
        int sets = earlier.stream().mapToInt(line -> ((Sets) readings.get(line)).values().size()).sum();
        boolean once = sets == 1 && entries.get(entries.size() - 2) == earlier.getFirst() && earlier.getFirst().entry().setNumber() == null;
        if (once && count.declaredSets() > 1) {
            SetValue value = ((Sets) readings.get(earlier.getFirst())).values().getFirst();
            readings.put(earlier.getFirst(), new Sets(Collections.nCopies(count.declaredSets(), value)));
            countLine = last;
        } else if (sets > 1 && sets == count.declaredSets()) {
            countLine = last;
        }
    }

    /** 질문에 답이 있으면 고른 해석을, 없으면 질문을 그대로 돌려준다. */
    private Reading answer(Line line, Reading reading, Questions questions, String memoId) {
        Reading current = reading;
        while (current instanceof Ambiguous ambiguous) {
            String key = key(ambiguous, line, memoId);
            List<Choice> choices = List.copyOf(ambiguous.options().keySet());
            String answer = questions.ask(line, key, ambiguous.type(), ambiguous.sample(), choices);
            if (answer == null) {
                line.review(LineKind.SET, ambiguous.type(), key);
                return ambiguous;
            }
            line.decidedBy(questions.evidence(key));
            if (answer.equals(Question.EXCLUDE)) {
                line.exclude(LineKind.SET, ReasonCode.EXCLUDED_BY_USER);
                return ambiguous;
            }
            current = ambiguous.options().entrySet().stream()
                    .filter(option -> option.getKey().value().equals(answer))
                    .map(Map.Entry::getValue)
                    .findFirst()
                    .orElseThrow();
        }
        if (current instanceof Unreadable unreadable) {
            line.reject(LineKind.SET, unreadable.reason());
        } else {
            line.accept(LineKind.SET);
        }
        return current;
    }

    private String key(Ambiguous ambiguous, Line line, String memoId) {
        return ambiguous.type() + ":" + switch (ambiguous.scope()) {
            case SHAPE -> ambiguous.shape();
            case EXERCISE -> memoId + ":" + entries.getFirst().number + ":" + ambiguous.shape();
            case LINE -> memoId + ":" + line.number;
        };
    }

    /** 횟수로 하던 종목에 이름 없이 시간만 적은 줄은 휴식일 수 있어 기록하지 않는다. 워밍업이라고 적은 줄은 휴식이 아니다. */
    private void rejectMixedMeasures() {
        Boolean timed = null;
        for (Line line : entries) {
            if (!(readings.get(line) instanceof Sets sets) || line.entry().warmup()) {
                continue;
            }
            boolean current = sets.values().getFirst().reps() == null;
            if (timed == null) {
                timed = current;
            } else if (timed != current) {
                reject(line, ReasonCode.UNKNOWN_NOTATION);
            }
        }
    }

    /**
     * 세트보다 뒤에 적힌 중량을 찾는다.
     *
     * @param withoutWeight 그 중량을 적용할 수 있는 앞의 줄을 담는다
     * @return 종목의 마지막 줄에 적힌 중량. 없으면 {@code null}
     */
    private Line findTrailingWeight(List<Line> withoutWeight) {
        List<Line> late = new ArrayList<>();
        boolean carrying = false;
        for (Line line : entries) {
            Reading reading = readings.get(line);
            if (reading instanceof Heading heading && heading.weight() != null) {
                if (withoutWeight.isEmpty()) {
                    carrying = true;
                } else {
                    late.add(line);
                }
            } else if (reading instanceof Sets sets) {
                SetValue first = sets.values().getFirst();
                if (first.weight() == null && !first.bodyweight() && !carrying) {
                    withoutWeight.add(line);
                }
                carrying |= sets.values().stream().anyMatch(value -> value.weight() != null);
            } else if (hidesWeight(line)) {
                carrying = true;
            }
        }
        if (late.isEmpty()) {
            return null;
        }
        Line only = late.getFirst();
        if (late.size() == 1 && only == entries.getLast() && ((Heading) readings.get(only)).declaredSets() == null) {
            return only;
        }
        // 중량이 앞 세트의 것인지 뒤 세트의 것인지 알 수 없다.
        late.forEach(line -> reject(line, ReasonCode.UNKNOWN_NOTATION));
        withoutWeight.forEach(line -> reject(line, ReasonCode.UNKNOWN_NOTATION));
        return null;
    }

    private void assignWeights() {
        int lastSets = lastSetsIndex();
        Carried carried = Carried.NONE;
        for (int i = 0; i < entries.size(); i++) {
            Line line = entries.get(i);
            switch (readings.get(line)) {
                case Sets sets -> carried = assignWeights(line, sets, carried);
                case Heading heading -> {
                    if (heading.weight() != null) {
                        carried = new Carried(heading.weight(), false, null);
                    }
                    if (line == countLine) {
                        line.accept(LineKind.SET);
                    } else if (i > lastSets) {
                        line.reject(ReasonCode.REPS_MISSING);
                    } else {
                        line.accept(LineKind.EXERCISE);
                    }
                }
                case Ambiguous ambiguous -> {
                    // 7/6/5도 답하기 전에는 세트별 중량일 수 있다.
                    if (line.entry().hasWeight() || ambiguous.type() == QuestionType.SLASH_MEANING) {
                        boolean pending = line.verdict() == Verdict.REVIEW;
                        carried = new Carried(null, true, pending ? line : null);
                    }
                }
                case Unreadable unreadable -> {
                    if (hidesWeight(line)) {
                        carried = new Carried(null, true, null);
                    }
                }
            }
        }
    }

    /** 중량을 적었지만 어느 세트의 것인지 확정하지 못한 줄인지. {@code 70/80/90}을 중량이라고 답한 줄도 해당한다. */
    private boolean hidesWeight(Line line) {
        return line.entry().hasWeight()
                || readings.get(line) instanceof Unreadable unreadable && unreadable.reason() == ReasonCode.REPS_MISSING;
    }

    /** 세트가 있거나 확인하면 세트가 될 마지막 줄의 위치. 없으면 -1 */
    private int lastSetsIndex() {
        for (int i = entries.size() - 1; i >= 0; i--) {
            Line line = entries.get(i);
            if (readings.get(line) instanceof Sets || line.verdict() == Verdict.REVIEW) {
                return i;
            }
        }
        return -1;
    }

    private Carried assignWeights(Line line, Sets sets, Carried before) {
        List<WorkoutSet> result = new ArrayList<>();
        Carried carried = before;
        for (SetValue value : sets.values()) {
            WrittenWeight weight = value.weight();
            boolean inherited = value.inherited();
            if (weight != null) {
                carried = new Carried(weight, false, null);
            } else if (!value.bodyweight()) {
                if (carried.blocked) {
                    // 앞 줄의 중량을 확정하지 못했으므로 이어받을 값도 알 수 없다.
                    if (carried.pending == null) {
                        line.reject(ReasonCode.UNKNOWN_NOTATION);
                    } else {
                        line.waitFor(carried.pending);
                    }
                    return carried;
                }
                weight = carried.weight;
                inherited = weight != null;
            }
            result.add(new WorkoutSet(line.number, value.outcome(), value.reps(), value.seconds(), value.meters(),
                    toWeight(weight), line.entry().warmup(), resolvedBy(line, weight, inherited)));
        }
        line.sets = List.copyOf(result);
        return carried;
    }

    private Weight toWeight(WrittenWeight weight) {
        if (weight == null) {
            return null;
        }
        Unit written = weight.unit() != null ? weight.unit() : unit;
        return new Weight(weight.value(), written != null ? written : Unit.KG);
    }

    private ResolvedBy resolvedBy(Line line, WrittenWeight weight, boolean inherited) {
        if (isDefaultUnit(weight)) {
            return ResolvedBy.DEFAULT;
        }
        if (line.evidence() != null) {
            return line.evidence();
        }
        return inherited || weight != null && weight.unit() == null ? ResolvedBy.GROUP : ResolvedBy.EXPLICIT;
    }

    private boolean isDefaultUnit(WrittenWeight weight) {
        return weight != null && weight.unit() == null && unit == null;
    }

    private void askTrailingWeight(Line trailing, List<Line> withoutWeight, Questions questions, String memoId) {
        WrittenWeight written = ((Heading) readings.get(trailing)).weight();
        String key = QuestionType.TRAILING_WEIGHT + ":" + memoId + ":" + trailing.number;
        Weight weight = toWeight(written);
        List<Line> targets = new ArrayList<>(withoutWeight);
        targets.add(trailing);
        String answer = null;
        for (Line line : targets) {
            answer = questions.ask(line, key, QuestionType.TRAILING_WEIGHT,
                    weight.value().toPlainString() + weight.unit().name().toLowerCase(Locale.ROOT),
                    List.of(new Choice("APPLY_TO_PREVIOUS", "앞의 세트에 모두 적용"),
                            new Choice("KEEP_WITHOUT_WEIGHT", "중량 없이 기록")));
        }
        if (answer == null) {
            targets.forEach(line -> line.review(QuestionType.TRAILING_WEIGHT, key));
        } else if (answer.equals("APPLY_TO_PREVIOUS")) {
            trailing.accept(LineKind.SET);
            ResolvedBy evidence = isDefaultUnit(written) ? ResolvedBy.DEFAULT : ResolvedBy.ANSWER;
            for (Line line : withoutWeight) {
                line.sets = line.sets.stream()
                        .map(set -> set.weight() != null ? set : new WorkoutSet(set.lineNumber(), set.outcome(),
                                set.reps(), set.durationSeconds(), set.distanceMeters(), weight, set.warmup(), set.resolvedBy().weaker(evidence)))
                        .toList();
            }
        } else if (answer.equals("KEEP_WITHOUT_WEIGHT")) {
            trailing.excludeByUser();
        } else {
            targets.forEach(Line::excludeByUser);
        }
    }

    /** {@code 스쿼트 5세트} 아래의 세트 수가 다르면 확인받는다. */
    private void checkDeclaredSets(Questions questions) {
        Line declaring = entries.stream()
                .filter(line -> line != countLine && readings.get(line) instanceof Heading heading && heading.declaredSets() != null
                        && line.verdict() == Verdict.READY)
                .findFirst()
                .orElse(null);
        if (declaring == null || !isSettled()) {
            return;
        }
        int declared = ((Heading) readings.get(declaring)).declaredSets();
        List<Line> targets = new ArrayList<>(linesWithSets());
        int sets = targets.stream().mapToInt(line -> line.sets.size()).sum();
        int warmups = (int) targets.stream().flatMap(line -> line.sets.stream()).filter(WorkoutSet::warmup).count();
        if (declared == sets || declared == sets - warmups) {
            return;
        }
        targets.addFirst(declaring);
        questions.askMismatch(targets, declaring);
    }

    private void reject(Line line, ReasonCode reason) {
        readings.put(line, new Unreadable(reason));
        line.reject(LineKind.SET, reason);
    }

    /** 답을 기다리는 줄이나 사용자가 뺀 줄이 없어 합계를 비교할 수 있는지 */
    boolean isSettled() {
        return complete && entries.stream().allMatch(line ->
                line.verdict() == Verdict.READY || line.verdict() == Verdict.UNPARSED);
    }

    List<Line> linesWithSets() {
        return entries.stream()
                .filter(line -> line.verdict() == Verdict.READY && !line.sets.isEmpty())
                .toList();
    }

    boolean matches(Total total) {
        int value = total.value().intValueExact();
        return value == total(total.label(), true) || value == total(total.label(), false);
    }

    /** 세트 수나 횟수의 합 */
    int total(Token.Label label, boolean withFailures) {
        return linesWithSets().stream()
                .flatMap(line -> line.sets.stream())
                .filter(set -> withFailures || set.outcome() == SetOutcome.SUCCESS)
                .mapToInt(set -> label == Token.Label.SETS ? 1 : set.reps() == null ? 0 : set.reps())
                .sum();
    }

    /**
     * 다음 세트가 이어받을 중량.
     *
     * @param blocked 앞 줄의 중량을 확정하지 못해 이어받을 수 없는지
     * @param pending 답을 기다리는 앞 줄. 없으면 {@code null}
     */
    private record Carried(WrittenWeight weight, boolean blocked, Line pending) {

        static final Carried NONE = new Carried(null, false, null);
    }
}
