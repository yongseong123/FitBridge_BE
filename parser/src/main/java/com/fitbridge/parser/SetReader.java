package com.fitbridge.parser;

import com.fitbridge.parser.Question.Choice;
import com.fitbridge.parser.Reading.Ambiguous;
import com.fitbridge.parser.Reading.Ambiguous.Scope;
import com.fitbridge.parser.Reading.Heading;
import com.fitbridge.parser.Reading.SetValue;
import com.fitbridge.parser.Reading.Sets;
import com.fitbridge.parser.Reading.Unreadable;
import com.fitbridge.parser.Reading.WrittenWeight;
import com.fitbridge.parser.Segment.Number;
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
    private static final int MAX_METERS = 1_000_000;
    private static final BigDecimal COMMON_MAX_REPS = BigDecimal.valueOf(30);

    static final Reading UNKNOWN = new Unreadable(ReasonCode.UNKNOWN_NOTATION);
    private static final Reading OUT_OF_RANGE = new Unreadable(ReasonCode.VALUE_OUT_OF_RANGE);
    private static final Reading REPS_MISSING = new Unreadable(ReasonCode.REPS_MISSING);

    private SetReader() {
    }

    static Reading read(List<Token> tokens) {
        if (tokens.stream().anyMatch(token -> token.type() == Type.UNKNOWN)) {
            return UNKNOWN;
        }
        int equals = Token.indexOf(tokens, Type.EQUALS);
        if (equals >= 0) {
            List<Token> tail = tokens.subList(equals + 1, tokens.size());
            if (tail.size() != 1 || !tail.getFirst().isNumber()) {
                return UNKNOWN;
            }
            return verifyTotal(read(tokens.subList(0, equals)), tail.getFirst());
        }
        if (SetSplitter.hasBracketPair(tokens)) {
            return SetSplitter.readBracketPairs(tokens);
        }
        Reading plain = readPlain(tokens);
        return plain.equals(UNKNOWN) ? SetSplitter.read(tokens) : plain;
    }

    /** 세트를 쉼표로 나열했거나 하나만 적은 줄을 읽는다. 다른 기호로 나열한 줄은 {@link SetSplitter}가 나눈다. */
    static Reading readPlain(List<Token> tokens) {
        if (tokens.stream().anyMatch(token ->
                token.type() == Type.ARROW || token.type() == Type.PLUS || token.type() == Type.DASH)) {
            return UNKNOWN;
        }
        List<Token> body = new ArrayList<>(tokens);
        body.removeIf(token -> token.type() == Type.OPEN || token.type() == Type.CLOSE);
        if (labelsAreDistinct(body)) {
            // 60kg/10회/3세트처럼 단위가 모두 다르면 구분 기호일 뿐이다.
            body.removeIf(token -> token.type() == Type.COMMA || token.type() == Type.SLASH);
        }
        joinSetCount(body);
        if (startsWithWeight(body)) {
            return UNKNOWN;
        }
        Reading weightList = readWeightList(body);
        return weightList != null ? weightList : readSegments(split(body));
    }

    /** {@code 60kg, 10회, x3}은 {@code 60kg 10회 x3}과 같다. 횟수가 여럿이면 어느 세트를 반복했는지 알 수 없어 그대로 둔다. */
    private static void joinSetCount(List<Token> tokens) {
        int size = tokens.size();
        boolean counted = size > 3 && tokens.getLast().isNumber() && !tokens.getLast().isLabelled()
                && tokens.get(size - 2).type() == Type.TIMES && tokens.get(size - 3).type() == Type.COMMA
                && tokens.get(size - 4).label() == Label.REPS;
        if (counted && tokens.stream().filter(token -> token.label().isEffort()).count() == 1) {
            tokens.remove(size - 3);
        }
    }

    /** {@code 60/10/3회}의 60은 중량일 수 있어, 마지막에만 적은 단위를 앞의 숫자에 붙이지 않는다. */
    private static boolean startsWithWeight(List<Token> tokens) {
        List<Token> numbers = tokens.stream().filter(Token::isNumber).toList();
        return numbers.size() > 2 && numbers.getLast().label() == Label.REPS
                && numbers.subList(0, numbers.size() - 1).stream().noneMatch(Token::isLabelled)
                && tokens.stream().noneMatch(token -> token.type() == Type.TIMES)
                && tokens.stream().anyMatch(token -> token.type() == Type.COMMA || token.type() == Type.SLASH)
                && numbers.getFirst().number().compareTo(numbers.getLast().number().multiply(BigDecimal.valueOf(3))) > 0;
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
        boolean each = Token.indexOf(rest, Type.EACH) >= 0 || Token.indexOf(rest, Type.PER) >= 0;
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
        if (single && segments.getFirst().slashWithoutUnit()) {
            Segment segment = segments.getFirst();
            if (segment.weight() == null && segment.numbers().stream().allMatch(number -> number.label() == Label.NONE)) {
                return askOrderedSlash(segment);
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
                // 2세트 8번, x3의 3은 횟수인지 세트 수인지 알 수 없다.
                if (!effortSeen && !repsAtTheEnd || segment.numbers().getFirst().afterTimes()) {
                    return UNKNOWN;
                }
                segment = segment.labelled(Label.REPS);
            } else if (segment.slashWithoutUnit()) {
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

            if (!segment.usesEveryNumber()) {
                return UNKNOWN;
            }
            Reading repeated = single ? askRepeatedReps(segment) : null;
            if (repeated != null) {
                return repeated;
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
            if (segment.numbers().stream().anyMatch(number -> number.mark() != null && !number.label().isEffort())) {
                // 60kg 실패 10회의 실패를 조용히 버리지 않는다.
                return UNKNOWN;
            }
            boolean guessed = weight != null && weight.unit() == null;
            if (guessed && (segment.bodyweight() || segment.numbers().getFirst().afterTimes() || effortSeen && carried == null)) {
                // 맨몸 10 2번이나 8번, x3 2번의 숫자를 중량으로 짐작하지 않는다.
                return UNKNOWN;
            }
            if (weight != null && carried != null && !effortSeen) {
                // 62.5kg, 10 2번의 10을 중량으로 읽으면 앞의 62.5kg이 사라진다.
                return UNKNOWN;
            }
            boolean inherited = weight == null && !segment.bodyweight() && carried != null;
            drafts.add(new Draft(
                    inherited ? carried : weight, inherited, segment.bodyweight(), efforts, segment.sets()));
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
        if (weight == null && sets == null || segment.numbers().stream().anyMatch(number -> number.mark() != null)) {
            return weight == null ? UNKNOWN : REPS_MISSING;
        }
        if (weight != null && !isValid(weight) || sets != null && !isWithin(sets, 1, MAX_SETS_PER_LINE)) {
            return OUT_OF_RANGE;
        }
        return new Heading(weight, sets == null ? null : sets.intValueExact());
    }

    /**
     * {@code 60/10/3}은 세트별 횟수보다 중량, 횟수, 세트의 순서일 때가 많아 {@code 7/6/5}와 따로 묻는다.
     * 점점 커지는 {@code 50/60/70}은 순서로 보지 않는다.
     */
    private static Reading askOrderedSlash(Segment segment) {
        List<Number> numbers = segment.numbers();
        boolean ordered = numbers.size() == 3 && !areSimilar(numbers)
                && numbers.getFirst().value().compareTo(numbers.get(1).value()) > 0
                && numbers.get(1).value().compareTo(COMMON_MAX_REPS) <= 0
                && numbers.getLast().value().compareTo(COMMON_MAX_REPS) <= 0;
        if (!ordered) {
            return askList(segment, "/");
        }
        Map<Choice, Reading> options = new LinkedHashMap<>();
        addOrders(options, segment, numbers.get(1).text(), numbers.getLast().text());
        options.put(new Choice("REPS_PER_SET", "세트별 횟수"), readRoles(segment.labelled(Label.REPS)));
        options.put(new Choice("WEIGHT_PER_SET", "세트별 중량"), REPS_MISSING);
        return new Ambiguous(QuestionType.NUMBER_ORDER, sample(numbers, "/"), Scope.SHAPE, "N/N/N", options);
    }

    /** 단위 없이 나열한 숫자가 세트별 횟수인지 중량인지 묻는다. */
    static Reading askList(Segment segment, String separator) {
        Map<Choice, Reading> options = new LinkedHashMap<>();
        options.put(new Choice("REPS_PER_SET", "세트별 횟수"), readRoles(segment.labelled(Label.REPS)));
        options.put(new Choice("WEIGHT_PER_SET", "세트별 중량"), REPS_MISSING);
        return new Ambiguous(QuestionType.SLASH_MEANING, sample(segment.numbers(), separator), Scope.SHAPE,
                "N(" + separator + "N)+", options);
    }

    private static String sample(List<Number> numbers, String separator) {
        return numbers.stream().map(Number::text).collect(Collectors.joining(separator));
    }

    private static void addOrders(Map<Choice, Reading> options, Segment segment, String first, String second) {
        boolean weight = segment.weight() != null;
        List<Label> repsFirst = weight ? List.of(Label.REPS, Label.SETS) : List.of(Label.WEIGHT, Label.REPS, Label.SETS);
        List<Label> setsFirst = weight ? List.of(Label.SETS, Label.REPS) : List.of(Label.WEIGHT, Label.SETS, Label.REPS);
        options.put(new Choice("WEIGHT_REPS_SETS", "중량, 횟수, 세트 (" + first + "회 " + second + "세트)"),
                readRoles(segment.labelled(repsFirst)));
        options.put(new Choice("WEIGHT_SETS_REPS", "중량, 세트, 횟수 (" + first + "세트 " + second + "회)"),
                readRoles(segment.labelled(setsFirst)));
    }

    /** 단위 없는 숫자의 순서를 정할 수 없으면 질문을 돌려준다. 정할 수 있으면 {@code null}. */
    private static Reading askOrder(Segment segment) {
        List<Number> loose = segment.withLabel(Label.NONE);
        boolean marked = segment.numbers().stream().anyMatch(number -> number.mark() != null);
        boolean onlyLoose = loose.size() == segment.numbers().size();
        boolean weightAndLoose = segment.weight() != null && loose.size() == segment.numbers().size() - 1;
        if (marked) {
            return null;
        }
        // 60 × 10 × 3처럼 곱셈으로 이으면 세트별 횟수를 나열한 것이 아니다.
        boolean multiplied = segment.numbers().stream().anyMatch(Number::afterTimes);
        Map<Choice, Reading> options = new LinkedHashMap<>();
        if (onlyLoose && loose.size() == 3 || weightAndLoose && loose.size() == 2) {
            String first = loose.get(loose.size() - 2).text();
            String second = loose.getLast().text();
            if (multiplied && onlyLoose && loose.getLast().value().compareTo(loose.getFirst().value()) > 0) {
                return askWeightPlace(segment, loose);
            }
            addOrders(options, segment, first, second);
            if (multiplied && first.equals(second)) {
                return options.values().iterator().next();
            }
            addRepsPerSet(options, segment, loose, multiplied);
            // 10 10 8처럼 크기가 비슷하면 세트별 횟수일 때가 많아, 60 10 3과 한 번에 묻지 않는다.
            String separator = multiplied ? "×" : areSimilar(loose) ? "~" : " ";
            String shape = (onlyLoose ? "N" + separator : "W ") + "N" + separator + "N";
            return new Ambiguous(QuestionType.NUMBER_ORDER, segment.sample(), Scope.SHAPE, shape, options);
        }
        if (onlyLoose && loose.size() == 2) {
            String first = loose.getFirst().text();
            String second = loose.getLast().text();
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
        if (onlyLoose && loose.size() > 3 && !multiplied) {
            List<Label> weightFirst = new ArrayList<>(Collections.nCopies(loose.size(), Label.REPS));
            weightFirst.set(0, Label.WEIGHT);
            addRepsPerSet(options, segment, loose, false);
            options.put(new Choice("WEIGHT_THEN_REPS", "맨 앞은 중량, 나머지는 세트별 횟수"), readRoles(segment.labelled(weightFirst)));
            return new Ambiguous(QuestionType.NUMBER_ORDER, segment.sample(), Scope.SHAPE, "N N N( N)+", options);
        }
        return null;
    }

    /** {@code 5x5x100}처럼 맨 뒤가 더 크면 중량을 뒤에 적었을 수 있어, 맨 앞이 중량인 {@code 60x10x3}과 따로 묻는다. */
    private static Reading askWeightPlace(Segment segment, List<Number> numbers) {
        String first = numbers.getFirst().text();
        String second = numbers.get(1).text();
        String last = numbers.getLast().text();
        Map<Choice, Reading> options = new LinkedHashMap<>();
        options.put(new Choice("SETS_REPS_WEIGHT", "세트, 횟수, 중량 (" + first + "세트 " + second + "회, 중량 " + last + ")"),
                readRoles(segment.labelled(List.of(Label.SETS, Label.REPS, Label.WEIGHT))));
        options.put(new Choice("REPS_SETS_WEIGHT", "횟수, 세트, 중량 (" + first + "회 " + second + "세트, 중량 " + last + ")"),
                readRoles(segment.labelled(List.of(Label.REPS, Label.SETS, Label.WEIGHT))));
        addOrders(options, segment, second, last);
        return new Ambiguous(QuestionType.NUMBER_ORDER, segment.sample(), Scope.SHAPE, "N×N×W", options);
    }

    private static void addRepsPerSet(
            Map<Choice, Reading> options, Segment segment, List<Number> loose, boolean multiplied) {
        if (!multiplied) {
            String reps = loose.stream().map(number -> number.text() + "회").collect(Collectors.joining(", "));
            options.put(new Choice("REPS_PER_SET", "세트별 횟수 (" + reps + ")"), readRoles(segment.labelled(Label.REPS)));
        }
    }

    /**
     * {@code 풀업 30}, {@code 풀업 10 3세트}의 단위 없는 숫자가 횟수인지 중량인지 묻는다. 이 형태가 아니면 {@code null}.
     */
    static Reading askRepsOrWeight(List<Token> tokens) {
        List<Token> numbers = tokens.stream().filter(Token::isNumber).toList();
        boolean counted = numbers.size() == 2 && numbers.getLast().label() == Label.SETS;
        boolean known = numbers.size() == 1 && tokens.size() == 1
                || counted && (tokens.size() == 2 || tokens.size() == 3 && tokens.get(1).type() == Type.TIMES);
        if (!known || numbers.getFirst().isLabelled()) {
            return null;
        }
        Token first = numbers.getFirst();
        Number reps = new Number(Label.REPS, first.number(), first.text(), null, false);
        Map<Choice, Reading> options = new LinkedHashMap<>();
        options.put(new Choice("REPS", "횟수 (" + first.text() + "회)"), build(List.of(
                new Draft(null, false, false, List.of(reps), counted ? numbers.getLast().number() : null))));
        options.put(new Choice("WEIGHT", "중량 (횟수는 적지 않음)"), REPS_MISSING);
        String sample = numbers.stream().map(Token::text).collect(Collectors.joining(" "));
        return new Ambiguous(QuestionType.NUMBER_ORDER, sample, Scope.SHAPE, counted ? "B N S" : "B N", options);
    }

    /** {@code 15개 12개 3세트}는 12개만 세 번인지 둘 다 세 번인지 알 수 없어 묻는다. 이 형태가 아니면 {@code null}. */
    private static Reading askRepeatedReps(Segment segment) {
        List<Number> efforts = segment.efforts();
        boolean known = efforts.size() == 2 && segment.sets() != null && segment.numbers().getLast().label() == Label.SETS
                && efforts.stream().allMatch(effort -> effort.label() == Label.REPS && effort.mark() == null);
        if (!known || !isWithin(segment.sets(), 1, MAX_SETS_PER_LINE)) {
            return null;
        }
        Draft first = new Draft(segment.weight(), false, segment.bodyweight(), List.of(efforts.getFirst()), null);
        Draft second = new Draft(segment.weight(), segment.weight() != null, segment.bodyweight(), List.of(efforts.getLast()), null);
        int sets = segment.sets().intValueExact();
        List<Draft> lastOnly = new ArrayList<>(List.of(first));
        List<Draft> all = new ArrayList<>();
        for (int i = 0; i < sets; i++) {
            lastOnly.add(second);
            all.addAll(List.of(first, second));
        }
        String both = efforts.getFirst().text() + ", " + efforts.getLast().text();
        Map<Choice, Reading> options = new LinkedHashMap<>();
        options.put(new Choice("LAST_REPS", "뒤의 횟수만 여러 세트 (" + efforts.getLast().text() + "를 " + sets + "세트)"), build(lastOnly));
        options.put(new Choice("ALL_REPS", "둘 다 여러 세트 (" + both + "를 " + sets + "번)"), build(all));
        if (sets == 2) {
            options.put(new Choice("ONE_EACH", "한 세트씩 모두 2세트 (" + both + ")"), build(List.of(first, second)));
        }
        return new Ambiguous(QuestionType.NUMBER_ORDER, segment.sample(), Scope.SHAPE, sets == 2 ? "R R 2S" : "R R S", options);
    }

    private static boolean areSimilar(List<Number> numbers) {
        BigDecimal min = numbers.stream().map(Number::value).min(BigDecimal::compareTo).orElseThrow();
        BigDecimal max = numbers.stream().map(Number::value).max(BigDecimal::compareTo).orElseThrow();
        return max.compareTo(COMMON_MAX_REPS) <= 0 && max.compareTo(min.multiply(BigDecimal.TWO)) <= 0;
    }

    static Reading readRoles(Segment segment) {
        return !segment.usesEveryNumber() ? UNKNOWN : build(List.of(new Draft(
                segment.weight(), false, segment.bodyweight(), segment.efforts(), segment.sets())));
    }

    static Reading build(List<Draft> written) {
        List<Draft> drafts = written.stream().map(Draft::withTimeOfDistance).toList();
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
                if (effort.mark() == SetOutcome.FAILURE && repeat > 1) {
                    // 60kg 10회 3세트 실패: 몇 번째 세트가 실패했는지 알 수 없다.
                    return UNKNOWN;
                }
                int min = effort.label() == Label.REPS && effort.mark() == SetOutcome.FAILURE ? 0 : 1;
                int max = effort.label() == Label.REPS ? MAX_REPS : effort.label() == Label.SECONDS ? MAX_SECONDS : MAX_METERS;
                if (!isWithin(effort.value(), min, max) || draft.time != null && !isWithin(draft.time, 1, MAX_SECONDS)) {
                    return OUT_OF_RANGE;
                }
                attempts.addAll(Collections.nCopies(repeat, new Attempt(draft, effort)));
            }
        }
        if (attempts.size() > MAX_SETS_PER_LINE) {
            return OUT_OF_RANGE;
        }

        boolean failed = efforts.stream().anyMatch(effort -> effort.mark() == SetOutcome.FAILURE);
        boolean unmarked = efforts.stream().anyMatch(effort -> effort.mark() == null);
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
            int value = attempt.effort.value().intValueExact();
            Label label = attempt.effort.label();
            Integer time = draft.time == null ? null : draft.time.intValueExact();
            // 45kg 12/10/8의 둘째 세트부터는 앞에 적힌 중량을 이어받은 것이다.
            boolean repeatedWeight = draft == previous && draft.efforts.size() > 1 && draft.weight != null;
            values.add(new SetValue(draft.weight, draft.inherited || repeatedWeight, draft.bodyweight,
                    label == Label.REPS ? value : null, label == Label.SECONDS ? Integer.valueOf(value) : time,
                    label == Label.DISTANCE ? value : null,
                    attempt.effort.mark() == null ? unmarked : attempt.effort.mark()));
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

    /** @param time 거리와 함께 적은 시간(초). 없으면 {@code null} */
    record Draft(WrittenWeight weight, boolean inherited, boolean bodyweight, List<Number> efforts, BigDecimal sets,
            BigDecimal time) {

        Draft(WrittenWeight weight, boolean inherited, boolean bodyweight, List<Number> efforts, BigDecimal sets) {
            this(weight, inherited, bodyweight, efforts, sets, null);
        }

        /** {@code 5km 30분}은 두 세트가 아니라 거리와 시간을 함께 적은 한 세트다. */
        private Draft withTimeOfDistance() {
            List<Number> distances = efforts.stream().filter(effort -> effort.label() == Label.DISTANCE).toList();
            List<Number> times = efforts.stream().filter(effort -> effort.label() == Label.SECONDS).toList();
            return efforts.size() == 2 && distances.size() == 1 && times.size() == 1
                    ? new Draft(weight, inherited, bodyweight, distances, sets, times.getFirst().value()) : this;
        }
    }

    private record Attempt(Draft draft, Number effort) {
    }
}
