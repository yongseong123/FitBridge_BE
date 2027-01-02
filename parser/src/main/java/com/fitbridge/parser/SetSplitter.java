package com.fitbridge.parser;

import com.fitbridge.parser.Question.Choice;
import com.fitbridge.parser.Reading.Ambiguous;
import com.fitbridge.parser.Reading.Ambiguous.Scope;
import com.fitbridge.parser.Reading.SetValue;
import com.fitbridge.parser.Reading.Sets;
import com.fitbridge.parser.Reading.Unreadable;
import com.fitbridge.parser.Reading.WrittenWeight;
import com.fitbridge.parser.Segment.Number;
import com.fitbridge.parser.SetReader.Draft;
import com.fitbridge.parser.Token.Label;
import com.fitbridge.parser.Token.Type;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * 한 줄에 나열한 세트를 세트마다 나눈다. {@link SetReader#readPlain}이 읽지 못한 줄만 받는다.
 *
 * <p>나눈 조각은 다시 {@link SetReader#readPlain}으로 읽는다. 조각 하나라도 읽지 못하면 줄 전체를 읽지 못한 것으로 본다.
 */
final class SetSplitter {

    private static final Reading UNKNOWN = SetReader.UNKNOWN;
    private static final Reading RANGE = new Unreadable(ReasonCode.REPS_RANGE);
    private static final Set<Type> SEPARATORS = EnumSet.of(Type.COMMA, Type.SLASH, Type.ARROW, Type.PLUS);

    private SetSplitter() {
    }

    static Reading read(List<Token> tokens) {
        Reading grouped = readGrouped(tokens);
        if (grouped != null) {
            return grouped;
        }
        if (countsBracket(tokens)) {
            return UNKNOWN;
        }
        List<Token> body = tokens.stream()
                .filter(token -> token.type() != Type.OPEN && token.type() != Type.CLOSE).toList();
        if (body.isEmpty()) {
            return UNKNOWN;
        }
        List<Function<List<Token>, Reading>> bodyForms = List.of(
                SetSplitter::readTimesList, SetSplitter::readWeightsOnce, SetSplitter::readTwoLists, SetSplitter::readList, SetSplitter::readPairs, SetSplitter::readGroups);
        for (Function<List<Token>, Reading> form : bodyForms) {
            Reading reading = form.apply(body);
            if (reading != null) {
                return reading;
            }
        }
        return UNKNOWN;
    }

    // ---- 괄호로 묶은 세트

    /** {@code 3세트 (60kg 10회 / 70kg 8회 / 80kg 5회)}나 {@code (10kg 12회 + 8kg 10회) 3세트}. 아니면 {@code null}. */
    private static Reading readGrouped(List<Token> tokens) {
        int open = Token.indexOf(tokens, Type.OPEN);
        int close = Token.indexOf(tokens, Type.CLOSE);
        boolean before = open == 1 && close == tokens.size() - 1;
        boolean after = open == 0 && close >= 0
                && (close == tokens.size() - 2 || close == tokens.size() - 3 && tokens.get(close + 1).type() == Type.TIMES);
        if (!before && !after) {
            return null;
        }
        Token count = before ? tokens.getFirst() : tokens.getLast();
        if (count.label() != Label.SETS || count.number().stripTrailingZeros().scale() > 0
                || count.number().compareTo(BigDecimal.valueOf(SetReader.MAX_SETS_PER_LINE)) > 0) {
            return null;
        }
        if (!(SetReader.read(tokens.subList(open + 1, close)) instanceof Sets inner) || inner.values().size() < 2) {
            return null;
        }
        int declared = count.number().intValueExact();
        if (before) {
            return inner.values().size() == declared ? inner : new Ambiguous(QuestionType.COUNT_MISMATCH, null, Scope.LINE, null,
                    Map.of(new Choice("USE_BODY", "적힌 세트 수를 무시하고 기록대로 저장"), inner));
        }
        if (inner.values().size() == declared) {
            // (60kg 10회 / 70kg 8회) 2세트는 두 번 했는지, 모두 두 세트인지 알 수 없다.
            return UNKNOWN;
        }
        List<Reading> repeated = new ArrayList<>();
        for (int i = 0; i < declared; i++) {
            repeated.add(inner);
        }
        return combine(repeated);
    }

    /** 괄호로 묶은 것에 세트 수를 적었는지. 세트 수가 마지막 세트에만 붙는다고 잘못 읽지 않게 한다. */
    private static boolean countsBracket(List<Token> tokens) {
        int close = Token.indexOf(tokens, Type.CLOSE);
        int next = close >= 0 && close + 1 < tokens.size() && tokens.get(close + 1).type() == Type.TIMES ? close + 2 : close + 1;
        return close >= 0 && next < tokens.size() && tokens.get(next).label() == Label.SETS;
    }

    /** {@code 60(10) 70(8)}처럼 단위 없는 숫자에 괄호로 묶은 숫자가 붙고, 다른 값도 있는지. 괄호를 빼고 읽으면 뜻이 달라진다. */
    static boolean hasBracketPair(List<Token> tokens) {
        return tokens.size() > 4 && IntStream.range(0, tokens.size() - 3).anyMatch(i -> isBracketPair(tokens, i));
    }

    private static boolean isBracketPair(List<Token> tokens, int start) {
        return isBare(tokens.get(start)) && tokens.get(start + 1).type() == Type.OPEN
                && isBare(tokens.get(start + 2)) && tokens.get(start + 3).type() == Type.CLOSE;
    }

    /** {@code 60(10) 70(8) 80(5)}. 모든 값이 이렇게 짝지어 있을 때만 읽는다. */
    static Reading readBracketPairs(List<Token> tokens) {
        List<Token> body = tokens.stream().filter(token -> token.type() != Type.COMMA).toList();
        if (body.size() % 4 != 0) {
            return UNKNOWN;
        }
        List<List<Token>> pairs = new ArrayList<>();
        for (int i = 0; i < body.size(); i += 4) {
            if (!isBracketPair(body, i)) {
                return UNKNOWN;
            }
            pairs.add(List.of(body.get(i), body.get(i + 2)));
        }
        return readEachPair(pairs);
    }

    // ---- 숫자만 나열한 목록

    /** {@code 40/50/60kg 12/10/8회}. 길이가 같은 중량 목록과 횟수 목록이 아니면 {@code null}. */
    private static Reading readTwoLists(List<Token> tokens) {
        int firstEnd = listEnd(tokens, 0);
        int secondStart = firstEnd < tokens.size() && tokens.get(firstEnd).type() == Type.TIMES ? firstEnd + 1 : firstEnd;
        if (secondStart >= tokens.size() || listEnd(tokens, secondStart) != tokens.size()) {
            return null;
        }
        List<Token> first = numbers(tokens.subList(0, firstEnd));
        List<Token> second = numbers(tokens.subList(secondStart, tokens.size()));
        if (first.size() < 2 || first.size() != second.size()) {
            return null;
        }
        Label firstLabel = listLabel(first);
        Label secondLabel = listLabel(second);
        boolean weights = firstLabel != null && firstLabel.isWeight();
        boolean reps = secondLabel == Label.REPS;
        if (weights && (reps || secondLabel == Label.NONE) || firstLabel == Label.NONE && reps) {
            return zip(first, second);
        }
        if (firstLabel != Label.NONE || secondLabel != Label.NONE) {
            return null;
        }
        Map<Choice, Reading> options = new LinkedHashMap<>();
        options.put(new Choice("WEIGHTS_REPS", "앞은 세트별 중량, 뒤는 세트별 횟수"), zip(first, second));
        options.put(new Choice("REPS_WEIGHTS", "앞은 세트별 횟수, 뒤는 세트별 중량"), zip(second, first));
        boolean pairs = first.size() == 2;
        if (pairs) {
            // 20/15 25/12는 20kg 15회, 25kg 12회일 수도 있다.
            options.put(new Choice("PAIRS", "세트마다 중량과 횟수"), zip(
                    List.of(first.getFirst(), second.getFirst()), List.of(first.getLast(), second.getLast())));
        }
        String sample = first.stream().map(Token::text).collect(Collectors.joining("/")) + " "
                + second.stream().map(Token::text).collect(Collectors.joining("/"));
        return new Ambiguous(QuestionType.NUMBER_ORDER, sample, Scope.SHAPE, pairs ? "N/N N/N" : "N/N/N N/N/N", options);
    }

    /** {@code 60x10, 8, 6}. 아니면 {@code null}. */
    private static Reading readTimesList(List<Token> tokens) {
        if (tokens.size() < 5 || tokens.get(1).type() != Type.TIMES || listEnd(tokens, 2) != tokens.size()
                || tokens.get(3).type() != Type.COMMA || !numbers(tokens).stream().allMatch(SetSplitter::isBare)) {
            return null;
        }
        Token first = tokens.getFirst();
        List<Token> reps = numbers(tokens.subList(2, tokens.size()));
        Token weight = first.as(Label.WEIGHT);
        String sample = first.text() + "x" + reps.stream().map(Token::text).collect(Collectors.joining(", "));
        String each = reps.stream().map(number -> number.text() + "회").collect(Collectors.joining(", "));
        return new Ambiguous(QuestionType.NUMBER_ORDER, sample, Scope.SHAPE, "N×N(,N)+", Map.of(
                new Choice("WEIGHT_THEN_REPS", "맨 앞은 중량, 나머지는 세트별 횟수 (중량 " + first.text() + ", " + each + ")"),
                SetReader.readRoles(segment(weight, reps, Label.REPS))));
    }

    /** {@code 60→70→80kg 10회}는 중량마다 한 세트일 때가 많지만, 올려 가다가 마지막에만 센 것일 수도 있어 묻는다. 아니면 {@code null}. */
    private static Reading readWeightsOnce(List<Token> tokens) {
        int end = 0;
        while (end + 2 < tokens.size() && tokens.get(end + 2).isNumber() && tokens.get(end + 1).type() == tokens.get(1).type()
                && tokens.get(end + 2).label() != Label.REPS) {
            end += 2;
        }
        Type separator = tokens.size() > 1 ? tokens.get(1).type() : null;
        boolean listed = separator == Type.ARROW || end >= 4 && (separator == Type.DASH || separator == Type.SLASH || separator == Type.COMMA);
        List<Token> weights = numbers(tokens.subList(0, end + 1));
        List<Token> rest = tokens.subList(end + 1, tokens.size()).stream().filter(token -> token.type() != Type.TIMES).toList();
        Label unit = listLabel(weights);
        if (!listed || weights.size() < 2 || unit == null || !unit.isWeight() || !weights.getLast().label().isWeight()
                || rest.size() != 1 || !rest.getFirst().isNumber() || rest.getFirst().label() != Label.REPS
                && !(isBare(rest.getFirst()) && tokens.get(end + 1).type() == Type.TIMES)) {
            return null;
        }
        Token reps = rest.getFirst();
        Map<Choice, Reading> options = new LinkedHashMap<>();
        options.put(new Choice("EACH_WEIGHT", "중량마다 한 세트씩 (" + weights.size() + "세트)"),
                zip(weights, weights.stream().map(weight -> reps).toList()));
        options.put(new Choice("LAST_WEIGHT", "마지막 중량만 (1세트)"), zip(List.of(weights.getLast().as(unit)), List.of(reps)));
        String sample = weights.stream().map(Token::text).collect(Collectors.joining(
                separator == Type.ARROW ? "→" : separator == Type.DASH ? "-" : separator == Type.SLASH ? "/" : ", ")) + " " + reps.text();
        return new Ambiguous(QuestionType.NUMBER_ORDER, sample, Scope.SHAPE, "W~W R", options);
    }

    private static Reading zip(List<Token> weights, List<Token> reps) {
        Label unit = listLabel(weights);
        List<Draft> drafts = new ArrayList<>();
        for (int i = 0; i < weights.size(); i++) {
            Token count = reps.get(i);
            drafts.add(new Draft(new WrittenWeight(weights.get(i).number(), unit.unit()), false, false,
                    List.of(new Number(Label.REPS, count.number(), count.text(), null, false)), null));
        }
        return SetReader.build(drafts);
    }

    /** {@code 60kg 10-10-8}, {@code 20, 20, 15}, {@code 60kg 10+5+3}, {@code 60kg/10/3}, {@code 60kg 8-10회}. 아니면 {@code null}. */
    private static Reading readList(List<Token> tokens) {
        if (tokens.size() > 1 && tokens.getLast().type() == Type.PLUS && tokens.get(tokens.size() - 2).isNumber()) {
            return RANGE;
        }
        boolean weightFirst = tokens.getFirst().label().isWeight();
        int start = weightFirst ? 1 : 0;
        boolean joined = weightFirst && tokens.size() > 1 && tokens.get(1).type() == Type.SLASH;
        if (joined || weightFirst && tokens.size() > 1 && tokens.get(1).type() == Type.TIMES) {
            start++;
        }
        if (start >= tokens.size() || listEnd(tokens, start) != tokens.size()) {
            return hasRange(tokens) ? RANGE : null;
        }
        List<Token> numbers = numbers(tokens.subList(start, tokens.size()));
        Label label = listLabel(numbers);
        if (numbers.size() < 2 || label != Label.NONE && label != Label.REPS) {
            return null;
        }
        Type separator = tokens.get(start + 1).type();
        Token weight = weightFirst ? tokens.getFirst() : null;
        if (separator == Type.PLUS) {
            return askPlus(weight, numbers);
        }
        if (separator == Type.DASH && numbers.size() == 2) {
            return weightFirst || label == Label.REPS ? RANGE : null;
        }
        if (joined && numbers.size() == 2 && label == Label.NONE) {
            return SetReader.readPlain(List.of(weight, numbers.getFirst(), numbers.getLast()));
        }
        boolean onlyTimes = numbers.stream().allMatch(number -> number.text().endsWith("번"));
        if (joined && numbers.size() == 2 && (onlyTimes || numbers.stream().anyMatch(SetSplitter::isBare))) {
            // 60kg/3/10회의 3과 60kg/8번/3번의 3은 세트 수일 수도, 한 세트의 횟수일 수도 있다.
            return UNKNOWN;
        }
        if (label == Label.NONE && weight == null) {
            return numbers.size() < 3 || separator == Type.SLASH ? null
                    : SetReader.askList(segment(null, numbers, Label.NONE), separator == Type.COMMA ? "," : "-");
        }
        if (!isRepsList(numbers, weightFirst)) {
            return UNKNOWN;
        }
        return SetReader.readRoles(segment(weight, numbers, Label.REPS));
    }

    /**
     * {@code 60kg/12개/3}의 3은 세트 수일 수 있고 {@code 60, 10회}의 60은 중량일 수 있다.
     * 단위를 모두 적었거나 {@code 12/10/8회}처럼 마지막에만 적었을 때 세트별 횟수로 본다.
     */
    private static boolean isRepsList(List<Token> numbers, boolean weightFirst) {
        long written = numbers.stream().filter(number -> number.label() == Label.REPS).count();
        if (written == numbers.size() || written == 0) {
            return true;
        }
        boolean onlyAtTheEnd = written == 1 && numbers.getLast().label() == Label.REPS;
        BigDecimal limit = numbers.getLast().number().multiply(BigDecimal.valueOf(3));
        return onlyAtTheEnd && (weightFirst || numbers.size() > 2) && numbers.getFirst().number().compareTo(limit) <= 0;
    }

    private static boolean hasRange(List<Token> tokens) {
        for (int i = 1; i + 1 < tokens.size(); i++) {
            boolean single = (i < 3 || tokens.get(i - 2).type() != Type.DASH) && (i + 2 >= tokens.size() || tokens.get(i + 2).type() != Type.DASH);
            if (tokens.get(i).type() == Type.DASH && isBare(tokens.get(i - 1)) && single
                    && tokens.get(i + 1).label() == Label.REPS) {
                return true;
            }
        }
        return false;
    }

    /** {@code 10+5+3}은 세트별 횟수일 수도, 잠깐 쉬며 이어서 한 한 세트일 수도 있다. {@code 8+2}의 2는 도움받은 횟수일 수도 있다. */
    private static Reading askPlus(Token weight, List<Token> numbers) {
        BigDecimal sum = numbers.stream().map(Token::number).reduce(BigDecimal.ZERO, BigDecimal::add);
        Map<Choice, Reading> options = new LinkedHashMap<>();
        String each = numbers.stream().map(number -> number.number().toPlainString() + "회").collect(Collectors.joining(", "));
        options.put(new Choice("REPS_PER_SET", "세트별 횟수 (" + each + ")"), SetReader.readRoles(segment(weight, numbers, Label.REPS)));
        options.put(new Choice("ONE_SET", "이어서 한 한 세트 (" + sum.toPlainString() + "회)"), oneSet(weight, sum));
        if (numbers.size() == 2) {
            BigDecimal alone = numbers.getFirst().number();
            options.put(new Choice("FIRST_ONLY", "앞의 " + alone.toPlainString() + "회만 (뒤는 도움받은 횟수)"), oneSet(weight, alone));
        }
        String sample = numbers.stream().map(Token::text).collect(Collectors.joining("+"));
        return new Ambiguous(QuestionType.NUMBER_ORDER, sample, Scope.SHAPE, numbers.size() == 2 ? "N+N" : "N+N(+N)+", options);
    }

    private static Reading oneSet(Token weight, BigDecimal reps) {
        return SetReader.readRoles(segment(weight, List.of(new Token(Type.NUMBER, Label.REPS, reps, reps.toPlainString())), Label.REPS));
    }

    private static Segment segment(Token weight, List<Token> numbers, Label label) {
        List<Number> result = new ArrayList<>();
        if (weight != null) {
            result.add(new Number(weight.label(), weight.number(), weight.text(), null, false));
        }
        numbers.forEach(number -> result.add(new Number(label, number.number(), number.text(), null, false)));
        return new Segment(List.copyOf(result), false, false);
    }

    /** 같은 기호로 이은 숫자 목록이 끝나는 위치. 숫자로 시작하지 않으면 {@code start} */
    private static int listEnd(List<Token> tokens, int start) {
        if (start >= tokens.size() || !tokens.get(start).isNumber()) {
            return start;
        }
        int end = start + 1;
        while (end + 1 < tokens.size() && tokens.get(end + 1).isNumber() && isListSeparator(tokens.get(end).type())
                && tokens.get(end).type() == tokens.get(start + 1).type()) {
            end += 2;
        }
        return end;
    }

    private static boolean isListSeparator(Type type) {
        return type == Type.COMMA || type == Type.SLASH || type == Type.DASH || type == Type.PLUS;
    }

    private static List<Token> numbers(List<Token> tokens) {
        return tokens.stream().filter(Token::isNumber).toList();
    }

    /** 목록 전체의 단위. {@code 40/50/60kg}처럼 일부에만 적혀 있어도 된다. 단위가 섞여 있으면 {@code null} */
    private static Label listLabel(List<Token> numbers) {
        List<Label> labels = numbers.stream().map(Token::label).filter(label -> label != Label.NONE).distinct().toList();
        return labels.isEmpty() ? Label.NONE : labels.size() == 1 ? labels.getFirst() : null;
    }

    private static boolean isBare(Token token) {
        return token.isNumber() && token.label() == Label.NONE;
    }

    // ---- 세트마다 나누기

    /** {@code 60x10, 70x8, 80x5}나 {@code 60/10, 70/8}. 숫자 두 개씩 짝지은 줄이 아니면 {@code null}. */
    private static Reading readPairs(List<Token> tokens) {
        List<List<Token>> pairs = new ArrayList<>();
        Type joint = null;
        int i = 0;
        while (i < tokens.size()) {
            if (!pairs.isEmpty() && SEPARATORS.contains(tokens.get(i).type()) && tokens.get(i).type() != joint) {
                i++;
            }
            if (i + 2 >= tokens.size() || !isBare(tokens.get(i)) || !isBare(tokens.get(i + 2))) {
                return null;
            }
            Type type = tokens.get(i + 1).type();
            boolean known = type == Type.TIMES || type == Type.SLASH || type == Type.DASH;
            if (!known || joint != null && type != joint) {
                return null;
            }
            joint = type;
            pairs.add(List.of(tokens.get(i), tokens.get(i + 2)));
            i += 3;
        }
        return pairs.size() < 2 ? null : readEachPair(pairs);
    }

    private static Reading readEachPair(List<List<Token>> pairs) {
        Token times = new Token(Type.TIMES, Label.NONE, null, "x");
        return combine(pairs.stream()
                .map(pair -> SetReader.readPlain(List.of(pair.getFirst(), times, pair.getLast()))).toList());
    }

    /** {@code 60kg 10회 → 70kg 8회}처럼 기호로 나눴거나 {@code 60kg 10회 70kg 8회}처럼 이어 적은 세트 */
    private static Reading readGroups(List<Token> tokens) {
        List<List<Token>> groups = new ArrayList<>();
        List<Token> current = new ArrayList<>();
        for (int i = 0; i < tokens.size(); i++) {
            Token token = tokens.get(i);
            if (SEPARATORS.contains(token.type())) {
                groups.add(current);
                current = new ArrayList<>();
                continue;
            }
            if (startsNextSet(current, tokens, i)) {
                groups.add(current);
                current = new ArrayList<>();
            }
            current.add(token);
        }
        groups.add(current);
        if (groups.size() < 2 || !groups.stream().allMatch(SetSplitter::isWholeSet)) {
            return null;
        }
        return combine(groups.stream().map(SetReader::readPlain).toList());
    }

    /** 중량과 횟수를 이미 적은 뒤에 다시 나온 중량, {@code 60x10 70x8}의 70, 또는 세트 수 뒤에 다시 나온 횟수 */
    private static boolean startsNextSet(List<Token> current, List<Token> tokens, int index) {
        Token token = tokens.get(index);
        if (!token.isNumber()) {
            return false;
        }
        if (token.label() == Label.REPS && !current.isEmpty() && current.getLast().label() == Label.SETS) {
            // 20개 2세트 15개의 15개는 세트 수를 적은 뒤에 나왔으므로 다음 세트다.
            return current.stream().anyMatch(earlier -> earlier.label() == Label.REPS);
        }
        boolean weight = current.stream().anyMatch(earlier -> earlier.label().isWeight());
        if (token.label().isWeight()) {
            return weight && current.stream().filter(Token::isNumber).count() > 1;
        }
        boolean multiplied = Token.indexOf(current, Type.TIMES) >= 0;
        boolean multiplies = index + 1 < tokens.size() && tokens.get(index + 1).type() == Type.TIMES;
        return isBare(token) && multiplied && multiplies && current.getLast().isNumber();
    }

    /** 횟수가 있거나 숫자가 둘 이상이어서 세트 하나로 읽을 수 있는 조각인지 */
    private static boolean isWholeSet(List<Token> group) {
        return group.stream().anyMatch(token -> token.label().isEffort())
                || group.stream().filter(Token::isNumber).count() > 1;
    }

    // ---- 합치기

    /** 조각을 순서대로 잇는다. 같은 것을 묻는 조각은 한 번만 묻고, 다른 것을 물으면 차례로 묻는다. */
    private static Reading combine(List<Reading> readings) {
        Ambiguous asked = null;
        for (Reading reading : readings) {
            if (reading instanceof Ambiguous ambiguous) {
                if (ambiguous.scope() == Scope.LINE && asked != null) {
                    return UNKNOWN;
                }
                asked = asked == null ? ambiguous : asked;
            } else if (!(reading instanceof Sets)) {
                return reading;
            }
        }
        if (asked == null) {
            return join(readings);
        }
        Ambiguous first = asked;
        Map<Choice, Reading> options = new LinkedHashMap<>();
        for (Choice choice : first.options().keySet()) {
            options.put(choice, combine(readings.stream().map(reading -> choose(reading, first, choice)).toList()));
        }
        return new Ambiguous(first.type(), first.sample(), first.scope(), first.shape(), options);
    }

    private static Reading choose(Reading reading, Ambiguous asked, Choice choice) {
        boolean same = reading instanceof Ambiguous ambiguous && ambiguous.type() == asked.type()
                && ambiguous.scope() == asked.scope() && String.valueOf(ambiguous.shape()).equals(String.valueOf(asked.shape()));
        return !same ? reading : ((Ambiguous) reading).options().entrySet().stream()
                .filter(option -> option.getKey().value().equals(choice.value()))
                .map(Map.Entry::getValue).findFirst().orElse(UNKNOWN);
    }

    private static Reading join(List<Reading> readings) {
        List<SetValue> values = new ArrayList<>();
        WrittenWeight weight = null;
        for (Reading reading : readings) {
            for (SetValue value : ((Sets) reading).values()) {
                SetValue own = value.inheriting(weight);
                if (own.weight() != null && values.stream().anyMatch(earlier -> earlier.weight() == null && !earlier.bodyweight())) {
                    // 10회 / 8회 / 60kg 6회의 앞 두 세트를 맨몸으로 확정하지 않는다.
                    return UNKNOWN;
                }
                if (own.weight() != null && own.weight().unit() == null && values.stream().anyMatch(SetValue::bodyweight)) {
                    // 맨몸/3번/10 2번의 10을 중량으로 짐작하지 않는다.
                    return UNKNOWN;
                }
                weight = own.weight() == null ? weight : own.weight();
                values.add(own);
            }
        }
        boolean mixed = values.stream().map(value -> value.reps() != null).distinct().count() > 1;
        return mixed ? UNKNOWN : values.size() > SetReader.MAX_SETS_PER_LINE
                ? new Unreadable(ReasonCode.VALUE_OUT_OF_RANGE) : new Sets(List.copyOf(values));
    }
}
