package com.fitbridge.parser;

import com.fitbridge.parser.Question.Choice;
import com.fitbridge.parser.Reading.Ambiguous;
import com.fitbridge.parser.Reading.Ambiguous.Scope;
import com.fitbridge.parser.Reading.Heading;
import com.fitbridge.parser.Reading.SetValue;
import com.fitbridge.parser.Reading.Sets;
import com.fitbridge.parser.Reading.Unreadable;
import com.fitbridge.parser.Reading.WrittenWeight;
import com.fitbridge.parser.Token.Label;
import com.fitbridge.parser.Token.Type;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** 한 줄의 숫자와 단위를 세트로 읽는다. 아는 형태가 아니면 추측하지 않고 해석하지 못했다고 답한다. */
final class SetReader {

    static final int MAX_SETS_PER_LINE = 50;

    private static final BigDecimal MAX_WEIGHT = BigDecimal.valueOf(1000);
    private static final int MAX_WEIGHT_SCALE = 3;
    private static final int MAX_REPS = 1000;
    private static final int MAX_SECONDS = 86_400;
    private static final BigDecimal COMMON_MAX_REPS = BigDecimal.valueOf(30);

    private static final Reading UNKNOWN = new Unreadable(ReasonCode.UNKNOWN_NOTATION);
    private static final Reading OUT_OF_RANGE = new Unreadable(ReasonCode.VALUE_OUT_OF_RANGE);
    private static final Reading REPS_MISSING = new Unreadable(ReasonCode.REPS_MISSING);

    private SetReader() {
    }

    static Reading read(List<Token> tokens) {
        if (tokens.stream().anyMatch(token -> token.type() == Type.UNKNOWN)) {
            return UNKNOWN;
        }
        int equals = indexOf(tokens, Type.EQUALS);
        if (equals >= 0) {
            List<Token> tail = tokens.subList(equals + 1, tokens.size());
            if (tail.size() != 1 || !tail.getFirst().isNumber()) {
                return UNKNOWN;
            }
            return verifyTotal(read(tokens.subList(0, equals)), tail.getFirst());
        }

        List<Token> body = new ArrayList<>(tokens);
        body.removeIf(token -> token.type() == Type.OPEN || token.type() == Type.CLOSE);
        if (labelsAreDistinct(body)) {
            // 60kg/10회/3세트처럼 단위가 모두 다르면 구분 기호일 뿐이다.
            body.removeIf(token -> token.type() == Type.COMMA || token.type() == Type.SLASH);
        }
        Reading weightList = readWeightList(body);
        return weightList != null ? weightList : readSegments(split(body));
    }

    private static boolean labelsAreDistinct(List<Token> tokens) {
        List<Token> numbers = tokens.stream().filter(Token::isNumber).toList();
        Set<Label> roles = EnumSet.noneOf(Label.class);
        for (Token number : numbers) {
            Label role = number.label().isWeight() ? Label.WEIGHT : number.label();
            if (role == Label.NONE || !roles.add(role)) {
                return false;
            }
        }
        return numbers.size() > 1;
    }

    /** {@code 50, 60, 70kg 각 2회}. 이 형태가 아니면 {@code null}. */
    private static Reading readWeightList(List<Token> tokens) {
        int last = -1;
        for (int i = 0; i < tokens.size(); i++) {
            if (tokens.get(i).label().isWeight()) {
                last = i;
            }
        }
        if (last < 2 || last % 2 != 0) {
            return null;
        }
        Label unit = tokens.get(last).label();
        List<WrittenWeight> weights = new ArrayList<>();
        for (int i = 0; i <= last; i++) {
            Token token = tokens.get(i);
            if (i % 2 == 1) {
                if (token.type() != Type.COMMA && token.type() != Type.SLASH) {
                    return null;
                }
            } else if (token.isNumber() && (token.label() == Label.NONE || token.label().isWeight())) {
                Label own = token.label() == Label.NONE ? unit : token.label();
                weights.add(new WrittenWeight(token.number(), own.unit()));
            } else {
                return null;
            }
        }

        List<Token> rest = tokens.subList(last + 1, tokens.size());
        if (rest.isEmpty()) {
            return REPS_MISSING;
        }
        boolean each = indexOf(rest, Type.EACH) >= 0 || indexOf(rest, Type.PER) >= 0;
        Token effort = null;
        Token sets = null;
        for (Token token : rest) {
            if (token.isNumber() && token.label().isEffort() && effort == null) {
                effort = token;
            } else if (token.isNumber() && token.label() == Label.SETS && sets == null) {
                sets = token;
            } else if (token.isNumber() || token.type() == Type.FAIL || token.type() == Type.SLASH) {
                return UNKNOWN;
            }
        }
        if (!each || effort == null) {
            return UNKNOWN;
        }
        List<Draft> drafts = new ArrayList<>();
        for (WrittenWeight weight : weights) {
            drafts.add(new Draft(weight, false, false, List.of(new Number(effort.label(), effort.number(), effort.text(), null, false)),
                    sets == null ? null : sets.number()));
        }
        return build(drafts);
    }

    /** 쉼표로 나눈 조각. */
    private static List<List<Token>> split(List<Token> tokens) {
        List<List<Token>> segments = new ArrayList<>();
        List<Token> current = new ArrayList<>();
        for (Token token : tokens) {
            if (token.type() == Type.COMMA) {
                segments.add(current);
                current = new ArrayList<>();
            } else {
                current.add(token);
            }
        }
        if (!current.isEmpty()) {
            segments.add(current);
        }
        return segments;
    }

    private static Reading readSegments(List<List<Token>> tokenSegments) {
        List<Segment> segments = new ArrayList<>();
        for (List<Token> tokens : tokenSegments) {
            Segment segment = Segment.of(tokens);
            if (segment == null) {
                return UNKNOWN;
            }
            segments.add(segment);
        }
        if (segments.isEmpty()) {
            return UNKNOWN;
        }

        boolean single = segments.size() == 1;
        if (single && segments.getFirst().slashWithoutUnit) {
            Segment segment = segments.getFirst();
            if (segment.weight() == null && segment.numbers.stream().allMatch(number -> number.label == Label.NONE)) {
                return askSlash(segment);
            }
        }
        boolean repsAtTheEnd = segments.size() >= 3
                && segments.getLast().isOnly(Label.REPS)
                && segments.subList(0, segments.size() - 1).stream().allMatch(segment -> segment.isOnly(Label.NONE));

        List<Draft> drafts = new ArrayList<>();
        WrittenWeight carried = null;
        boolean effortSeen = false;
        for (int i = 0; i < segments.size(); i++) {
            Segment segment = segments.get(i);
            if (segment.isOnly(Label.NONE) && !single) {
                // 45kg 12회, 10, 8 또는 12, 10, 8회처럼 나열한 숫자는 횟수로 본다.
                if (!effortSeen && !repsAtTheEnd) {
                    return UNKNOWN;
                }
                segment = segment.labelled(Label.REPS);
            } else if (segment.slashWithoutUnit) {
                if (segment.weight() == null && carried == null) {
                    return UNKNOWN;
                }
                segment = segment.labelled(Label.REPS);
            } else {
                Reading question = single ? askOrder(segment) : null;
                if (question != null) {
                    return question;
                }
                segment = segment.withRoles();
                if (segment == null) {
                    return UNKNOWN;
                }
            }

            WrittenWeight weight = segment.weight();
            List<Number> efforts = segment.efforts();
            if (efforts.isEmpty()) {
                if (single) {
                    return heading(segment);
                }
                if (i > 0 || weight == null || segment.sets() != null) {
                    return UNKNOWN;
                }
                carried = weight;
                continue;
            }
            boolean inherited = weight == null && !segment.bodyweight && carried != null;
            drafts.add(new Draft(
                    inherited ? carried : weight, inherited, segment.bodyweight, efforts, segment.sets()));
            if (weight != null) {
                carried = weight;
            }
            effortSeen = true;
        }
        return drafts.isEmpty() ? UNKNOWN : build(drafts);
    }

    private static Reading heading(Segment segment) {
        WrittenWeight weight = segment.weight();
        BigDecimal sets = segment.sets();
        if (weight == null && sets == null || segment.numbers.stream().anyMatch(number -> number.mark != null)) {
            return weight == null ? UNKNOWN : REPS_MISSING;
        }
        if (weight != null && !isValid(weight) || sets != null && !isWithin(sets, 1, MAX_SETS_PER_LINE)) {
            return OUT_OF_RANGE;
        }
        return new Heading(weight, sets == null ? null : sets.intValueExact());
    }

    private static Reading askSlash(Segment segment) {
        Map<Choice, Reading> options = new LinkedHashMap<>();
        options.put(new Choice("REPS_PER_SET", "세트별 횟수"), readRoles(segment.labelled(Label.REPS)));
        options.put(new Choice("WEIGHT_PER_SET", "세트별 중량"), REPS_MISSING);
        String sample = segment.numbers.stream().map(number -> number.text).collect(Collectors.joining("/"));
        return new Ambiguous(QuestionType.SLASH_MEANING, sample, Scope.SHAPE, "N(/N)+", options);
    }

    /** 단위 없는 숫자의 순서를 정할 수 없으면 질문을 돌려준다. 정할 수 있으면 {@code null}. */
    private static Reading askOrder(Segment segment) {
        List<Number> loose = segment.withLabel(Label.NONE);
        boolean marked = segment.numbers.stream().anyMatch(number -> number.mark != null);
        boolean onlyLoose = loose.size() == segment.numbers.size();
        boolean weightAndLoose = segment.weight() != null && loose.size() == segment.numbers.size() - 1;
        if (marked) {
            return null;
        }
        // 60 × 10 × 3처럼 곱셈으로 이으면 세트별 횟수를 나열한 것이 아니다.
        boolean multiplied = segment.numbers.stream().anyMatch(Number::afterTimes);
        Map<Choice, Reading> options = new LinkedHashMap<>();
        if (onlyLoose && loose.size() == 3 || weightAndLoose && loose.size() == 2) {
            List<Label> repsFirst = onlyLoose
                    ? List.of(Label.WEIGHT, Label.REPS, Label.SETS) : List.of(Label.REPS, Label.SETS);
            List<Label> setsFirst = onlyLoose
                    ? List.of(Label.WEIGHT, Label.SETS, Label.REPS) : List.of(Label.SETS, Label.REPS);
            Reading asReps = readRoles(segment.labelled(repsFirst));
            String first = loose.get(loose.size() - 2).text;
            String second = loose.getLast().text;
            if (multiplied && first.equals(second)) {
                return asReps;
            }
            options.put(new Choice("WEIGHT_REPS_SETS", "중량, 횟수, 세트 (" + first + "회 " + second + "세트)"), asReps);
            options.put(new Choice("WEIGHT_SETS_REPS", "중량, 세트, 횟수 (" + first + "세트 " + second + "회)"),
                    readRoles(segment.labelled(setsFirst)));
            addRepsPerSet(options, segment, loose, multiplied);
            // 10 10 8처럼 크기가 비슷하면 세트별 횟수일 때가 많아, 60 10 3과 한 번에 묻지 않는다.
            String separator = multiplied ? "×" : areSimilar(loose) ? "~" : " ";
            String shape = (onlyLoose ? "N" + separator : "W ") + "N" + separator + "N";
            return new Ambiguous(QuestionType.NUMBER_ORDER, segment.sample(), Scope.SHAPE, shape, options);
        }
        if (onlyLoose && loose.size() == 2) {
            String first = loose.getFirst().text;
            String second = loose.getLast().text;
            options.put(new Choice("WEIGHT_REPS", "중량, 횟수 (중량 " + first + ", " + second + "회)"),
                    readRoles(segment.labelled(List.of(Label.WEIGHT, Label.REPS))));
            options.put(new Choice("REPS_SETS", "횟수, 세트 (" + first + "회 " + second + "세트)"),
                    readRoles(segment.labelled(List.of(Label.REPS, Label.SETS))));
            options.put(new Choice("SETS_REPS", "세트, 횟수 (" + first + "세트 " + second + "회)"),
                    readRoles(segment.labelled(List.of(Label.SETS, Label.REPS))));
            addRepsPerSet(options, segment, loose, multiplied);
            // 숫자 두 개의 뜻은 종목마다 다를 수 있어 종목 단위로 묻는다.
            return new Ambiguous(QuestionType.NUMBER_ORDER, segment.sample(), Scope.EXERCISE,
                    multiplied ? "N×N" : "N N", options);
        }
        return null;
    }

    private static void addRepsPerSet(
            Map<Choice, Reading> options, Segment segment, List<Number> loose, boolean multiplied) {
        if (!multiplied) {
            String reps = loose.stream().map(number -> number.text + "회").collect(Collectors.joining(", "));
            options.put(new Choice("REPS_PER_SET", "세트별 횟수 (" + reps + ")"), readRoles(segment.labelled(Label.REPS)));
        }
    }

    private static boolean areSimilar(List<Number> numbers) {
        BigDecimal min = numbers.stream().map(Number::value).min(BigDecimal::compareTo).orElseThrow();
        BigDecimal max = numbers.stream().map(Number::value).max(BigDecimal::compareTo).orElseThrow();
        return max.compareTo(COMMON_MAX_REPS) <= 0 && max.compareTo(min.multiply(BigDecimal.TWO)) <= 0;
    }

    private static Reading readRoles(Segment segment) {
        return build(List.of(new Draft(
                segment.weight(), false, segment.bodyweight, segment.efforts(), segment.sets())));
    }

    private static Reading build(List<Draft> drafts) {
        List<Number> efforts = drafts.stream().flatMap(draft -> draft.efforts.stream()).toList();
        if (efforts.stream().map(Number::label).distinct().count() > 1) {
            return UNKNOWN;
        }
        List<Attempt> attempts = new ArrayList<>();
        for (Draft draft : drafts) {
            if (draft.weight != null && !isValid(draft.weight)) {
                return OUT_OF_RANGE;
            }
            int repeat = 1;
            if (draft.sets != null) {
                if (draft.efforts.size() > 1) {
                    return UNKNOWN;
                }
                if (!isWithin(draft.sets, 1, MAX_SETS_PER_LINE)) {
                    return OUT_OF_RANGE;
                }
                repeat = draft.sets.intValueExact();
            }
            for (Number effort : draft.efforts) {
                if (effort.mark == SetOutcome.FAILURE && repeat > 1) {
                    // 60kg 10회 3세트 실패: 몇 번째 세트가 실패했는지 알 수 없다.
                    return UNKNOWN;
                }
                int min = effort.label == Label.REPS && effort.mark == SetOutcome.FAILURE ? 0 : 1;
                if (!isWithin(effort.value, min, effort.label == Label.REPS ? MAX_REPS : MAX_SECONDS)) {
                    return OUT_OF_RANGE;
                }
                attempts.addAll(Collections.nCopies(repeat, new Attempt(draft, effort)));
            }
        }
        if (attempts.size() > MAX_SETS_PER_LINE) {
            return OUT_OF_RANGE;
        }

        boolean failed = efforts.stream().anyMatch(effort -> effort.mark == SetOutcome.FAILURE);
        boolean unmarked = efforts.stream().anyMatch(effort -> effort.mark == null);
        if (failed && unmarked) {
            Map<Choice, Reading> options = new LinkedHashMap<>();
            options.put(new Choice("SUCCESS", "나머지는 성공"), sets(attempts, SetOutcome.SUCCESS));
            options.put(new Choice("UNKNOWN", "모르겠음 (합계에서 제외)"), sets(attempts, SetOutcome.UNKNOWN));
            return new Ambiguous(QuestionType.REST_OUTCOME, null, Scope.LINE, null, options);
        }
        return sets(attempts, SetOutcome.SUCCESS);
    }

    private static Sets sets(List<Attempt> attempts, SetOutcome unmarked) {
        List<SetValue> values = new ArrayList<>();
        Draft previous = null;
        for (Attempt attempt : attempts) {
            Draft draft = attempt.draft;
            int value = attempt.effort.value.intValueExact();
            boolean reps = attempt.effort.label == Label.REPS;
            // 45kg 12/10/8의 둘째 세트부터는 앞에 적힌 중량을 이어받은 것이다.
            boolean repeatedWeight = draft == previous && draft.efforts.size() > 1 && draft.weight != null;
            values.add(new SetValue(draft.weight, draft.inherited || repeatedWeight, draft.bodyweight,
                    reps ? value : null, reps ? null : value, attempt.effort.mark == null ? unmarked : attempt.effort.mark));
            previous = draft;
        }
        return new Sets(List.copyOf(values));
    }

    /** {@code 10회 × 7세트 = 70}의 70은 검증에만 쓴다. */
    private static Reading verifyTotal(Reading reading, Token total) {
        if (reading instanceof Ambiguous ambiguous) {
            Map<Choice, Reading> options = new LinkedHashMap<>();
            ambiguous.options().forEach((choice, option) -> options.put(choice, verifyTotal(option, total)));
            return new Ambiguous(
                    ambiguous.type(), ambiguous.sample(), ambiguous.scope(), ambiguous.shape(), options);
        }
        if (!(reading instanceof Sets sets)) {
            return reading instanceof Unreadable ? reading : UNKNOWN;
        }
        int reps = 0;
        BigDecimal volume = BigDecimal.ZERO;
        for (SetValue value : sets.values()) {
            if (value.reps() == null) {
                return UNKNOWN;
            }
            reps += value.reps();
            if (value.weight() != null) {
                volume = volume.add(value.weight().value().multiply(BigDecimal.valueOf(value.reps())));
            }
        }
        boolean matchesReps = total.number().compareTo(BigDecimal.valueOf(reps)) == 0;
        boolean matchesVolume = total.number().compareTo(volume) == 0;
        boolean matches = switch (total.label()) {
            case NONE -> matchesReps || matchesVolume;
            case REPS -> matchesReps;
            case KG, LB -> matchesVolume;
            case SETS -> total.number().compareTo(BigDecimal.valueOf(sets.values().size())) == 0;
            default -> false;
        };
        return matches ? reading : new Ambiguous(QuestionType.COUNT_MISMATCH, null, Scope.LINE, null,
                Map.of(new Choice("USE_BODY", "합계를 무시하고 기록대로 저장"), reading));
    }

    private static boolean isValid(WrittenWeight weight) {
        return weight.value().compareTo(MAX_WEIGHT) <= 0 && weight.value().scale() <= MAX_WEIGHT_SCALE;
    }

    private static boolean isWithin(BigDecimal value, int min, int max) {
        return value.stripTrailingZeros().scale() <= 0
                && value.compareTo(BigDecimal.valueOf(min)) >= 0
                && value.compareTo(BigDecimal.valueOf(max)) <= 0;
    }

    private static int indexOf(List<Token> tokens, Type type) {
        for (int i = 0; i < tokens.size(); i++) {
            if (tokens.get(i).type() == type) {
                return i;
            }
        }
        return -1;
    }

    private record Number(Label label, BigDecimal value, String text, SetOutcome mark, boolean afterTimes) {

        Number as(Label newLabel) {
            return new Number(newLabel, value, text, mark, afterTimes);
        }
    }

    private record Draft(
            WrittenWeight weight, boolean inherited, boolean bodyweight, List<Number> efforts, BigDecimal sets) {
    }

    private record Attempt(Draft draft, Number effort) {
    }

    /** 쉼표 사이의 한 조각. */
    private record Segment(List<Number> numbers, boolean bodyweight, boolean slashWithoutUnit) {

        /** 아는 형태가 아니면 {@code null}. */
        static Segment of(List<Token> tokens) {
            List<Number> numbers = new ArrayList<>();
            boolean bodyweight = false;
            boolean slash = false;
            boolean afterTimes = false;
            for (int i = 0; i < tokens.size(); i++) {
                Token token = tokens.get(i);
                Token next = i + 1 < tokens.size() ? tokens.get(i + 1) : null;
                switch (token.type()) {
                    case NUMBER -> numbers.add(new Number(token.label(), token.number(), token.text(), null, afterTimes));
                    case FAIL, SUCCESS -> {
                        if (numbers.isEmpty() || numbers.getLast().mark != null) {
                            return null;
                        }
                        SetOutcome mark = token.type() == Type.FAIL ? SetOutcome.FAILURE : SetOutcome.SUCCESS;
                        int target = markTarget(numbers);
                        Number number = numbers.get(target);
                        numbers.set(target, new Number(number.label, number.value, number.text, mark, number.afterTimes));
                    }
                    case EACH -> {
                        // 각 12kg은 적힌 값을 그대로 쓴다. 다른 자리의 각은 뜻을 알 수 없다.
                        if (next == null || !next.label().isWeight()) {
                            return null;
                        }
                    }
                    case PER -> {
                        if (numbers.isEmpty()) {
                            return null;
                        }
                    }
                    case BODYWEIGHT -> bodyweight = true;
                    case SLASH -> {
                        if (i == 0 || !tokens.get(i - 1).isNumber() || next == null || !next.isNumber()) {
                            return null;
                        }
                        slash = true;
                    }
                    case TIMES -> { }
                    default -> {
                        return null;
                    }
                }
                afterTimes = token.type() == Type.TIMES;
            }
            if (numbers.isEmpty()) {
                return null;
            }
            Segment segment = new Segment(List.copyOf(numbers), bodyweight, false);
            return slash ? segment.withSlashes(tokens) : segment;
        }

        /** 60kg 10회 실패처럼 표시가 뒤에 몰려 있으면 횟수에 붙인다. */
        private static int markTarget(List<Number> numbers) {
            int last = numbers.size() - 1;
            if (numbers.get(last).label != Label.SETS) {
                return last;
            }
            for (int i = last; i >= 0; i--) {
                if (numbers.get(i).label.isEffort()) {
                    return i;
                }
            }
            return last;
        }

        private Segment withSlashes(List<Token> tokens) {
            List<Token> joined = new ArrayList<>();
            int first = indexOf(tokens, Type.SLASH);
            int end = first - 1;
            for (int i = first - 1; i < tokens.size() && (tokens.get(i).isNumber() || tokens.get(i).type() == Type.SLASH); i++) {
                boolean expectsNumber = (i - first + 1) % 2 == 0;
                if (expectsNumber != tokens.get(i).isNumber()) {
                    break;
                }
                if (expectsNumber) {
                    joined.add(tokens.get(i));
                }
                end = i;
            }
            if (tokens.subList(end + 1, tokens.size()).stream().anyMatch(token -> token.type() == Type.SLASH)) {
                return null;
            }
            Label label = joined.getLast().label();
            boolean sameLabel = joined.stream().allMatch(token -> token.label() == Label.NONE || token.label() == label);
            if (!sameLabel || label.isWeight() || label == Label.SETS) {
                return null;
            }
            int start = (int) tokens.subList(0, first - 1).stream().filter(Token::isNumber).count();
            List<Number> relabelled = new ArrayList<>(numbers);
            for (int i = start; i < start + joined.size(); i++) {
                relabelled.set(i, relabelled.get(i).as(label));
            }
            boolean othersLabelled = relabelled.stream().filter(number -> number.label == Label.NONE).count()
                    == (label == Label.NONE ? joined.size() : 0);
            return othersLabelled ? new Segment(List.copyOf(relabelled), bodyweight, label == Label.NONE) : null;
        }

        /** 단위 없는 숫자의 역할을 위치로 정한다. 정할 수 없으면 {@code null}. */
        Segment withRoles() {
            List<Number> loose = withLabel(Label.NONE);
            boolean weight = weight() != null;
            boolean effort = !efforts().isEmpty();
            boolean sets = sets() != null;
            boolean marked = numbers.stream().anyMatch(number -> number.mark != null);
            if (count(Label.SETS) > 1 || numbers.stream().filter(number -> number.label.isWeight()).count() > 1) {
                return null;
            }
            if (loose.isEmpty()) {
                return this;
            }
            if (weight && !effort && !sets && (marked || loose.size() == 1)) {
                // 90kg 1(실패) 1, 60kg × 10
                return labelled(Label.REPS);
            }
            if (weight && !effort && loose.size() == 1) {
                return labelled(Label.REPS);
            }
            if (effort) {
                int firstEffort = firstEffortIndex();
                List<Label> labels = new ArrayList<>();
                for (Number number : loose) {
                    boolean before = numbers.indexOf(number) < firstEffort;
                    Label label = before ? Label.WEIGHT : Label.SETS;
                    boolean taken = before ? weight : sets || !number.afterTimes;
                    if (taken || labels.contains(label)) {
                        return null;
                    }
                    labels.add(label);
                }
                return labelled(labels);
            }
            if (!weight && sets && loose.size() == 2) {
                return labelled(List.of(Label.WEIGHT, Label.REPS));
            }
            return null;
        }

        private int firstEffortIndex() {
            for (int i = 0; i < numbers.size(); i++) {
                if (numbers.get(i).label.isEffort()) {
                    return i;
                }
            }
            return numbers.size();
        }

        boolean isOnly(Label label) {
            return numbers.size() == 1 && numbers.getFirst().label == label && !bodyweight;
        }

        List<Number> withLabel(Label label) {
            return numbers.stream().filter(number -> number.label == label).toList();
        }

        private long count(Label label) {
            return withLabel(label).size();
        }

        /** 단위 없는 숫자에 모두 같은 역할을 준다. */
        Segment labelled(Label label) {
            return labelled(Collections.nCopies(withLabel(Label.NONE).size(), label));
        }

        /** 단위 없는 숫자에 앞에서부터 차례로 역할을 준다. */
        Segment labelled(List<Label> labels) {
            List<Number> result = new ArrayList<>();
            int next = 0;
            for (Number number : numbers) {
                result.add(number.label == Label.NONE ? number.as(labels.get(next++)) : number);
            }
            return new Segment(List.copyOf(result), bodyweight, false);
        }

        WrittenWeight weight() {
            return numbers.stream()
                    .filter(number -> number.label.isWeight())
                    .findFirst()
                    .map(number -> new WrittenWeight(number.value, number.label.unit()))
                    .orElse(null);
        }

        List<Number> efforts() {
            return numbers.stream().filter(number -> number.label.isEffort()).toList();
        }

        BigDecimal sets() {
            return numbers.stream()
                    .filter(number -> number.label == Label.SETS)
                    .findFirst()
                    .map(Number::value)
                    .orElse(null);
        }

        String sample() {
            return numbers.stream().map(number -> number.text).collect(Collectors.joining(" "));
        }
    }
}
